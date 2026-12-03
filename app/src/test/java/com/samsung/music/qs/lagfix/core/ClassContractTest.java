/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/** Fixture classes mirror the members seen in the One UI 9 System UI dex. */
public class ClassContractTest {
    // "moved" legacy renderer: int stepX, no waveStyles
    static class Legacy {
        static class MultiWaveAreaTrackRenderer {
            final int stepX = 2;
        }
    }

    // "moved" colourful renderer and its style
    static class Colorful {
        static class MultiWaveAreaTrackRenderer {
            List<Object> waveStyles;

            void setWaveStyles(List<Object> styles) {
                waveStyles = styles;
            }

            static class WaveStyle {
                int stepX = 2;
            }
        }
    }

    static class Other {
        static class MultiWaveAreaTrackRenderer {
            static int stepX; // static: must not match
        }

        static class SecPanelWindowBlurInteractor {
            Object getSemBlurInfoBuilder(long radius) { // wrong parameter type
                return null;
            }
        }
    }

    static class Blur {
        static class SecPanelWindowBlurInteractor {
            Object getSemBlurInfoBuilder(int radius) {
                return null;
            }
        }
    }

    @Test
    public void nameMatchesOnlyWholeSimpleName() {
        ClassContract c = HookTargets.CONTRACT_WAVE_STYLE;
        assertTrue(c.nameMatches("com.android.systemui.media.x.MultiWaveAreaTrackRenderer$WaveStyle"));
        assertFalse(c.nameMatches("com.android.systemui.media.x.OtherMultiWaveAreaTrackRenderer$WaveStyle"));
        assertFalse(c.nameMatches("MultiWaveAreaTrackRenderer$WaveStyle"));
        assertTrue(HookTargets.CONTRACT_LEGACY_RENDERER.nameMatches("a.b.MultiWaveAreaTrackRenderer"));
    }

    @Test
    public void legacyAndColourfulRenderersAreToldApart() {
        List<Class<?>> renderers = List.of(Legacy.MultiWaveAreaTrackRenderer.class,
                Colorful.MultiWaveAreaTrackRenderer.class, Other.MultiWaveAreaTrackRenderer.class);
        assertSame(Legacy.MultiWaveAreaTrackRenderer.class, HookTargets.CONTRACT_LEGACY_RENDERER.unique(renderers));
        assertSame(Colorful.MultiWaveAreaTrackRenderer.class, HookTargets.CONTRACT_COLORFUL_RENDERER.unique(renderers));
        assertSame(Colorful.MultiWaveAreaTrackRenderer.WaveStyle.class,
                HookTargets.CONTRACT_WAVE_STYLE.unique(List.of(Colorful.MultiWaveAreaTrackRenderer.WaveStyle.class)));
    }

    @Test
    public void methodParameterTypesMustMatchExactly() {
        assertTrue(HookTargets.CONTRACT_BLUR_INTERACTOR.matches(Blur.SecPanelWindowBlurInteractor.class));
        assertFalse(HookTargets.CONTRACT_BLUR_INTERACTOR.matches(Other.SecPanelWindowBlurInteractor.class));
    }

    @Test
    public void ambiguousMatchesAreRefused() {
        // Two different classes both satisfy the blur contract: refuse to pick one.
        assertNull(HookTargets.CONTRACT_BLUR_INTERACTOR.unique(List.of(
                Blur.SecPanelWindowBlurInteractor.class, Twin.SecPanelWindowBlurInteractor.class)));
        assertNull(HookTargets.CONTRACT_BLUR_INTERACTOR.unique(List.of()));
    }

    static class Twin {
        static class SecPanelWindowBlurInteractor {
            Object getSemBlurInfoBuilder(int radius) {
                return null;
            }
        }
    }

    @Test
    public void everyContractHasAUniqueId() {
        assertEquals(HookTargets.CONTRACTS.size(),
                HookTargets.CONTRACTS.stream().map(c -> c.id).distinct().count());
        assertTrue(HookTargets.CONTRACT_COLOR_EXTRACTOR.describe().contains("extractColorsFromDrawable(android.graphics.drawable.Drawable)"));
    }

    static class Callbacks {
        static class FrameHolder {
            Object owner;

            void doFrame(long frameTimeNanos) {}
        }
    }

    static class StaticCallbacks {
        static class FrameHolder {
            static Object owner;

            void doFrame(long frameTimeNanos) {}
        }
    }

    @Test
    public void anyTypeFieldMustBeAnInstanceField() {
        ClassContract contract = ClassContract.builder("frame", "FrameHolder")
                .field("owner").method("doFrame", "long").build();
        assertTrue(contract.matches(Callbacks.FrameHolder.class));
        assertFalse(contract.matches(StaticCallbacks.FrameHolder.class));
        assertTrue(contract.describe().contains("field owner"));
        assertSame(Callbacks.FrameHolder.class,
                contract.unique(List.of(Callbacks.FrameHolder.class, StaticCallbacks.FrameHolder.class)));
    }
}
