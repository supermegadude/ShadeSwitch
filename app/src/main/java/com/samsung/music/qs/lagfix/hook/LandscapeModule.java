/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Landscape & video: the part of the first pull-down after a rotation that can be removed safely.
 *
 * <p>Measured on the S23 Ultra with YouTube full screen: while the shade is hidden Android doesn't
 * give the shade window the new orientation, and System UI applies it on the next swipe (Samsung logs
 * "Orientation is changed while Shade window was hidden"). That one-off relayout stalls the status
 * bar by ~75–340 ms per rotation and about 0.5–1 s on the first landscape pull after System UI starts.
 * Most of it is layout that has to run for the new size; moving it earlier was tried (re-applying
 * the hidden window's layout params right after a rotation) and does nothing: the window stays at its
 * old size until it is shown. The video, the blur and the media card are not part of it.
 *
 * <p>What this module removes is repeated image decoding: QuickStar custom tile images are opened and
 * decoded on the main thread by {@code QuickSettingSceneViewModel.openDrawableFromUri(Uri)} every time
 * the tile grid is rebuilt (after each rotation, for one). The decoded Bitmap is kept per image file
 * (device, inode, size and modification time, read through the same content provider) and a new
 * BitmapDrawable is returned each call. A changed file is decoded again. Like the colour cache, this
 * hook returns its own result instead of proceed()'s on a hit.
 */
final class LandscapeModule extends HookModule implements HookRuntime.ReportSource {
    private static final int MAX_IMAGES = 16;
    private static final long MAX_IMAGE_BYTES = 24L * 1024 * 1024;

    private final LinkedHashMap<String, Entry> images = new LinkedHashMap<>(16, 0.75f, true);
    private long imageBytes;
    private volatile long imageHits, imageMisses, imageUncacheable;
    /** Time of Samsung's own open + decode (misses) and of the reuse path (hits). */
    private volatile long decodeNanos, decodeCount, hitNanos, hitCount;
    private volatile boolean lowMemoryRegistered;
    private volatile Method getCurrentUser;

    private record Entry(String stamp, Bitmap bitmap) {}

    LandscapeModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_LANDSCAPE);
    }

    @Override
    void install(ClassLoader loader) {
        runtime.addReportSource(id, this);
        resolveClass(loader, HookTargets.TILE_IMAGE_CACHE, HookTargets.QS_SCENE_VIEW_MODEL,
                HookTargets.CONTRACT_QS_SCENE_VIEW_MODEL, this::hookTileImages, null);
    }

    private void hookTileImages(Class<?> viewModel) {
        String hookId = HookTargets.TILE_IMAGE_CACHE;
        Method open = findDeclared(viewModel, HookTargets.OPEN_DRAWABLE_FROM_URI, 1);
        if (open == null || open.getParameterTypes()[0] != Uri.class || !Drawable.class.isAssignableFrom(open.getReturnType())) {
            runtime.missing(hookId, HookTargets.OPEN_DRAWABLE_FROM_URI + "(Uri) not found");
            return;
        }
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(open).setId(hookId).intercept(chain -> {
                long start = System.nanoTime();
                String key = null;
                String stamp = null;
                try {
                    state.hits.incrementAndGet();
                    if (runtime.config().tileImagesActive() && chain.getArg(0) instanceof Uri uri) {
                        key = uri.toString();
                        stamp = stamp(uri);
                        if (stamp == null) {
                            imageUncacheable++;
                        } else {
                            Bitmap cached = lookup(key, stamp);
                            Context context = runtime.context();
                            if (cached != null && context != null) {
                                Drawable drawable = new BitmapDrawable(context.getResources(), cached);
                                imageHits++;
                                state.applied.incrementAndGet();
                                hitNanos += System.nanoTime() - start;
                                hitCount++;
                                if (runtime.verbose(id)) debug("tile image reused: " + uri.getLastPathSegment());
                                return drawable;
                            }
                        }
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    stamp = null;
                }
                long decodeStart = System.nanoTime();
                Object result = chain.proceed();
                try {
                    if (result instanceof BitmapDrawable) {
                        decodeNanos += System.nanoTime() - decodeStart;
                        decodeCount++;
                    }
                    if (stamp != null && result instanceof BitmapDrawable drawable) {
                        Bitmap bitmap = drawable.getBitmap();
                        if (bitmap != null && !bitmap.isRecycled() && !bitmap.isMutable()) {
                            imageMisses++;
                            store(key, stamp, bitmap);
                        } else {
                            imageUncacheable++;
                        }
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                }
                return result;
            });
            runtime.attached(hookId, viewModel.getSimpleName() + "." + open.getName() + "(Uri)");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    /**
     * Identity of the image file behind {@code uri}: device, inode, size and modification time, read
     * through the same provider Samsung opens. Null (don't cache) for another user's image, a pipe or
     * anything that isn't a regular file. On a cache hit this open replaces Samsung's own
     * openInputStream on the same provider, so the hook adds no IPC there; it removes the decode.
     */
    private String stamp(Uri uri) {
        if (!"content".equals(uri.getScheme()) || uri.getEncodedUserInfo() != null) return null;
        if (currentUser() != 0) return null;
        Context context = runtime.context();
        if (context == null) return null;
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) return null;
            StructStat st = Os.fstat(pfd.getFileDescriptor());
            if (!OsConstants.S_ISREG(st.st_mode)) return null;
            return st.st_dev + ":" + st.st_ino + ":" + st.st_size + ":" + st.st_mtim.tv_sec + "." + st.st_mtim.tv_nsec;
        } catch (Throwable unreadable) {
            return null;
        }
    }

    /** ActivityManager.getCurrentUser() (public static, hidden); -1 if unavailable, which disables caching. */
    private int currentUser() {
        try {
            Method method = getCurrentUser;
            if (method == null) getCurrentUser = method = android.app.ActivityManager.class.getMethod("getCurrentUser");
            Object user = method.invoke(null);
            return user instanceof Integer i ? i : -1;
        } catch (Throwable unavailable) {
            return -1;
        }
    }

    private synchronized Bitmap lookup(String key, String stamp) {
        Entry entry = images.get(key);
        if (entry == null) return null;
        if (!entry.stamp().equals(stamp) || entry.bitmap().isRecycled()) {
            images.remove(key);
            imageBytes -= entry.bitmap().getAllocationByteCount();
            return null;
        }
        return entry.bitmap();
    }

    private synchronized void store(String key, String stamp, Bitmap bitmap) {
        long size = bitmap.getAllocationByteCount();
        if (size > MAX_IMAGE_BYTES / 2) return;
        registerLowMemory();
        Entry old = images.put(key, new Entry(stamp, bitmap));
        if (old != null) imageBytes -= old.bitmap().getAllocationByteCount();
        imageBytes += size;
        Iterator<Map.Entry<String, Entry>> it = images.entrySet().iterator();
        while ((images.size() > MAX_IMAGES || imageBytes > MAX_IMAGE_BYTES) && it.hasNext()) {
            Entry evicted = it.next().getValue();
            imageBytes -= evicted.bitmap().getAllocationByteCount();
            it.remove();
        }
    }

    /** Drops the cache when Android reports low memory. */
    private void registerLowMemory() {
        if (lowMemoryRegistered) return;
        Context context = runtime.context();
        if (context == null) return;
        lowMemoryRegistered = true;
        context.registerComponentCallbacks(new ComponentCallbacks() {
            @Override
            public void onConfigurationChanged(Configuration config) {}

            @Override
            @SuppressWarnings("deprecation")
            public void onLowMemory() {
                clearImages();
            }
        });
    }

    private synchronized void clearImages() {
        images.clear();
        imageBytes = 0;
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.tileImagesActive() && !next.tileImagesActive()) clearImages();
    }

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        bundle.putLong("tile_image_hits", imageHits);
        bundle.putLong("tile_image_misses", imageMisses);
        bundle.putLong("tile_image_uncacheable", imageUncacheable);
        long decodes = decodeCount, hits = hitCount;
        bundle.putLong("tile_image_decode_us", decodes == 0 ? -1 : decodeNanos / decodes / 1000);
        bundle.putLong("tile_image_hit_us", hits == 0 ? -1 : hitNanos / hits / 1000);
        synchronized (this) {
            bundle.putInt("tile_image_count", images.size());
            bundle.putLong("tile_image_bytes", imageBytes);
        }
        return bundle;
    }

    @Override
    public void reset() {
        imageHits = imageMisses = imageUncacheable = 0;
        hitNanos = hitCount = decodeNanos = decodeCount = 0;
    }
}
