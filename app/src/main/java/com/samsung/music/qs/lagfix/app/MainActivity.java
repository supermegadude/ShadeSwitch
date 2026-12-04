/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.app;

import com.samsung.music.qs.lagfix.BuildConfig;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.samsung.music.qs.lagfix.R;
import com.samsung.music.qs.lagfix.core.AnimationPolicy;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.OptimizationCatalog;
import com.samsung.music.qs.lagfix.core.OptimizationModule;
import com.samsung.music.qs.lagfix.core.Presets;
import com.samsung.music.qs.lagfix.core.StatusEvaluator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
import org.json.JSONObject;

/**
 * Status banner plus two tiers: Simple (animation style, six presets, the animation & lag check and a
 * Quick Health Check) and Advanced
 * (per-module controls synced with the presets, hook inspector, shade-timing benchmark, logs).
 */
public final class MainActivity extends Activity {
    private static final int PREVIEW_LOG_LINES = 14;
    private static final long HEALTH_TIMEOUT_MS = 6_000;
    private static final int BENCH_PULLS = 5;
    private static final String UI_PREFS = "ui";
    private static final String KEY_ADVANCED = "advanced";
    private static final String KEY_BENCH_PHASE = "bench_phase";
    private static final String KEY_BENCH_RESTORE = "bench_restore";
    /** Settings to go back to after "Compare with Stock" (JSON of ModuleConfig.toMap). */
    private static final String KEY_COMPARE_RESTORE = "compare_restore";

    private enum Phase { IDLE, BASELINE, OPTIMIZED, DONE }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean healthRunning = new AtomicBoolean();
    private ConfigStore store;
    private SharedPreferences ui;
    private Ui v;
    private boolean binding;

    private Diagnostics.FrameworkInfo lastFramework = new Diagnostics.FrameworkInfo();
    private StatusStore.Report lastReport;
    private ModuleConfig lastConfig = ModuleConfig.DEFAULTS;
    private StatusEvaluator.Verdict lastVerdict;

    // Banner
    private TextView bannerTitle, bannerDetail;
    private Button restartButton;
    // Tabs
    private Button tabBasic, tabAdvanced;
    private LinearLayout basicPane, advancedPane;
    // Simple
    private final Map<String, LinearLayout> presetCards = new LinkedHashMap<>();
    private final Map<AnimationPolicy.Style, LinearLayout> animOptions = new LinkedHashMap<>();
    private TextView animStyleNote, checkReadout;
    private Button compareButton;
    /** Developer options → Animator duration scale, read by the app (NaN until read). */
    private float phoneScale = Float.NaN;
    private TextView presetHeader;
    private TextView healthSummary;
    private LinearLayout healthList;
    private Button healthButton;
    private TextView basicDevice;
    // Advanced
    private Switch master, waveSwitch, blurSwitch, colorsSwitch, tileImagesSwitch, verboseSwitch, profilingSwitch;
    private SeekBar legacySeek, colorfulSeek, blurSeek, waveFpsSeek, animSeek, animDurationSeek;
    private Button animModeSystem, animModeFixed, animModeRelative;
    private TextView animDurationLabel;
    private TextView legacyLabel, colorfulLabel, blurLabel, waveStatus, blurStatus, colorsStatus, tileImagesStatus, advancedPreset;
    private TextView waveFpsLabel, waveFpsStatus, animLabel, animStatus, systemText, customizerText;
    private Button compileButton, revertButton, checkButton;
    /** Advanced sections by layer, and each catalogue entry's view, for search and collapse. */
    private final Map<OptimizationModule.Layer, LinearLayout> layerBodies = new LinkedHashMap<>();
    private final Map<OptimizationModule.Layer, LinearLayout> layerCards = new LinkedHashMap<>();
    private final Map<OptimizationModule.Layer, TextView> layerHeaders = new LinkedHashMap<>();
    private final Map<OptimizationModule, View> entryViews = new LinkedHashMap<>();
    private String searchQuery = "";
    private final Map<String, CheckBox> logModules = new LinkedHashMap<>();
    private TextView inspectorText, benchText, shadeText, timingsText, logsText, deviceText, connectionNote;
    private Button benchStart, benchNext, benchCancel;

    private final ContentObserver reportObserver = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            refresh();
        }
    };
    private final Runnable serviceListener = this::refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        store = ConfigStore.get(this);
        ui = getSharedPreferences(UI_PREFS, MODE_PRIVATE);
        v = new Ui(this);

        ScrollView root = findViewById(R.id.root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout content = findViewById(R.id.content);

        TextView appTitle = v.text("ShadeSwitch", 26);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setPadding(0, v.dp(16), 0, 0);
        content.addView(appTitle);
        content.addView(v.muted("Quick Settings lag fixes for Samsung One UI"));

        buildBanner(content);
        buildTabs(content);
        basicPane = v.column();
        advancedPane = v.column();
        content.addView(basicPane);
        content.addView(advancedPane);
        buildBasic(basicPane);
        buildAdvanced(advancedPane);
        buildDiagnostics(advancedPane);
        applySearch();
        showAdvanced(ui.getBoolean(KEY_ADVANCED, false));
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(Uri.parse(Contract.STATUS_URI), true, reportObserver);
        ModuleApp.addListener(serviceListener);
        refresh();
        ping(false);
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(reportObserver);
        ModuleApp.removeListener(serviceListener);
        super.onStop();
    }

    // ================================================================ layout

    private void buildBanner(LinearLayout content) {
        LinearLayout card = v.card(content, null);
        bannerTitle = v.text("Checking…", 19);
        bannerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(bannerTitle);
        bannerDetail = v.body("");
        card.addView(bannerDetail);
        restartButton = v.button("Restart System UI", x -> confirmRestart());
        restartButton.setVisibility(View.GONE);
        v.buttons(card, v.button("Refresh", x -> ping(true)), restartButton);
    }

    private void buildTabs(LinearLayout content) {
        LinearLayout row = v.row();
        ((LinearLayout.LayoutParams) row.getLayoutParams()).topMargin = v.dp(12);
        tabBasic = v.button("Simple", x -> showAdvanced(false));
        tabAdvanced = v.button("Advanced", x -> showAdvanced(true));
        row.addView(tabBasic);
        row.addView(tabAdvanced);
        content.addView(row);
    }

    private void showAdvanced(boolean advanced) {
        ui.edit().putBoolean(KEY_ADVANCED, advanced).apply();
        basicPane.setVisibility(advanced ? View.GONE : View.VISIBLE);
        advancedPane.setVisibility(advanced ? View.VISIBLE : View.GONE);
        styleTab(tabBasic, !advanced);
        styleTab(tabAdvanced, advanced);
    }

    private void styleTab(Button tab, boolean selected) {
        tab.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tab.setBackgroundResource(selected ? R.drawable.card_selected : R.drawable.card_background);
        tab.setTextColor(getColor(selected ? R.color.accent : R.color.muted));
    }

    // ---------------------------------------------------------------- Simple

    /** One of the four animation styles offered in Simple mode. */
    private record AnimChoice(AnimationPolicy.Style style, String title, String detail,
                              UnaryOperator<ModuleConfig.Builder> change) {}

    private static final List<AnimChoice> ANIM_CHOICES = List.of(
            new AnimChoice(AnimationPolicy.Style.NATIVE, "Native  ·  1.0x",
                    "Samsung's full-length animations, played out completely, even if Developer options speeds the phone up. Smoothest.",
                    c -> c.animFixed(ModuleConfig.NATIVE_ANIM_DURATION)),
            new AnimChoice(AnimationPolicy.Style.SNAPPY, "Snappy  ·  0.75x",
                    "A quarter quicker than Samsung's design, and never slower than your phone-wide speed. Every frame still plays.",
                    c -> c.animFixed(ModuleConfig.SNAPPY_ANIM_DURATION)),
            new AnimChoice(AnimationPolicy.Style.FAST, "Fast  ·  0.35x",
                    "Near-instant panels and pop-ups, never slower than your phone-wide speed. Can feel abrupt.",
                    c -> c.animFixed(ModuleConfig.FAST_ANIM_DURATION)),
            new AnimChoice(AnimationPolicy.Style.SYSTEM, "System default",
                    "Follow Developer options → Animator duration scale, like stock.",
                    ModuleConfig.Builder::animSystem));

    private void buildBasic(LinearLayout pane) {
        buildAnimationStyle(pane);

        presetHeader = v.title("Choose a preset");
        presetHeader.setPadding(v.dp(4), v.dp(20), 0, 0);
        pane.addView(presetHeader);
        pane.addView(v.muted("Tap a card to apply it. Changes reach System UI instantly; no reboot. Fine-tune anything in Advanced."));
        for (Presets.Preset preset : Presets.ALL) buildPresetCard(pane, preset);

        buildLagCheck(pane);

        LinearLayout health = v.card(pane, "Quick Health Check");
        health.addView(v.muted("Checks that the module is enabled, loaded into System UI, talking to this app, and that each optimisation found its target on your firmware."));
        healthButton = v.primary("Run Quick Health Check", x -> runHealthCheck());
        health.addView(healthButton);
        healthSummary = v.body("");
        healthSummary.setTypeface(Typeface.DEFAULT_BOLD);
        healthSummary.setPadding(0, v.dp(8), 0, 0);
        health.addView(healthSummary);
        healthList = v.column();
        health.addView(healthList);

        LinearLayout device = v.card(pane, "This phone");
        basicDevice = v.mono("");
        device.addView(basicDevice);
        buildAbout(pane);
    }

    private void buildAnimationStyle(LinearLayout pane) {
        LinearLayout card = v.card(pane, "Animation style");
        card.addView(v.muted("How long Quick Settings animations take: opening the panel, tile icons, and the Wi-Fi and "
                + "Bluetooth pop-ups. Only System UI changes; apps keep your phone's own setting."));
        for (AnimChoice choice : ANIM_CHOICES) {
            LinearLayout option = v.column();
            option.setBackgroundResource(R.drawable.option_background);
            option.setPadding(v.dp(14), v.dp(10), v.dp(14), v.dp(10));
            ((LinearLayout.LayoutParams) option.getLayoutParams()).topMargin = v.dp(8);
            TextView title = v.body(choice.title());
            title.setTypeface(Typeface.DEFAULT_BOLD);
            option.addView(title);
            option.addView(v.muted(choice.detail()));
            option.setClickable(true);
            option.setFocusable(true);
            option.setOnClickListener(x -> setAnimStyle(choice));
            animOptions.put(choice.style(), option);
            card.addView(option);
        }
        animStyleNote = v.muted("");
        animStyleNote.setPadding(0, v.dp(8), 0, 0);
        card.addView(animStyleNote);
    }

    private void buildPresetCard(LinearLayout pane, Presets.Preset preset) {
        LinearLayout card = v.card(pane, null);
        LinearLayout head = v.row();
        ((LinearLayout.LayoutParams) head.getLayoutParams()).topMargin = 0;
        TextView icon = v.text(preset.icon, 26);
        icon.setLayoutParams(new LinearLayout.LayoutParams(v.dp(46), LinearLayout.LayoutParams.WRAP_CONTENT));
        head.addView(icon);
        LinearLayout titles = v.column();
        titles.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView title = v.text(preset.title, 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(title);
        if (preset.id.equals(Presets.DEFAULT)) {
            TextView tag = chip("Recommended");
            tag.setTextColor(getColor(R.color.accent));
            tag.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = v.dp(2);
            tag.setLayoutParams(params);
            titles.addView(tag);
        }
        head.addView(titles);
        card.addView(head);

        TextView summary = v.body(preset.summary);
        summary.setPadding(0, v.dp(8), 0, 0);
        card.addView(summary);

        LinearLayout badges = v.row();
        ((LinearLayout.LayoutParams) badges.getLayoutParams()).topMargin = v.dp(10);
        badges.setGravity(android.view.Gravity.TOP);
        for (int i = 0; i < preset.badges.size(); i++) {
            Presets.Badge badge = preset.badges.get(i);
            SpannableStringBuilder text = new SpannableStringBuilder(badge.label.toUpperCase(java.util.Locale.ROOT));
            text.setSpan(new ForegroundColorSpan(getColor(R.color.muted)), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new RelativeSizeSpan(0.85f), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int start = text.length() + 1;
            text.append('\n').append(badge.value);
            text.setSpan(new StyleSpan(Typeface.BOLD), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView chip = chip("");
            chip.setText(text);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i < preset.badges.size() - 1) params.rightMargin = v.dp(6);
            chip.setLayoutParams(params);
            badges.addView(chip);
        }
        card.addView(badges);

        TextView bestFor = v.muted("Best for: " + preset.bestFor);
        bestFor.setPadding(0, v.dp(8), 0, 0);
        card.addView(bestFor);

        StringBuilder bullets = new StringBuilder("What this does\n");
        for (String change : preset.changes) bullets.append("✓  ").append(change).append('\n');
        bullets.append("\nTrade-off\n");
        for (String tradeoff : preset.tradeoffs) bullets.append("–  ").append(tradeoff).append('\n');
        TextView details = v.muted(bullets.toString().trim());
        details.setPadding(0, v.dp(6), 0, 0);
        details.setVisibility(View.GONE);
        Button more = v.button("Details ▾", null);
        more.setOnClickListener(x -> {
            boolean open = details.getVisibility() != View.VISIBLE;
            details.setVisibility(open ? View.VISIBLE : View.GONE);
            more.setText(open ? "Hide details ▴" : "Details ▾");
        });
        more.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        Button use = v.button("Use this preset", x -> applyPreset(preset.id));
        use.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        v.buttons(card, more, use);
        card.addView(details);

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(x -> applyPreset(preset.id));
        presetCards.put(preset.id, card);
    }

    private TextView chip(String text) {
        TextView chip = v.text(text, 12);
        chip.setBackgroundResource(R.drawable.chip);
        chip.setPadding(v.dp(8), v.dp(5), v.dp(8), v.dp(5));
        return chip;
    }

    private void buildLagCheck(LinearLayout pane) {
        LinearLayout card = v.card(pane, "Animation & lag check");
        card.addView(v.muted("See the difference in about a minute:"));
        TextView steps = v.body("1.  Pull Quick Settings all the way down (swipe down twice).\n"
                + "2.  Tap Auto rotate or Wi-Fi and watch the tile icon animate.\n"
                + "3.  Long-press Wi-Fi or Bluetooth. The detail panel should slide open smoothly, then close it.\n"
                + "4.  Tap Compare with Stock, repeat steps 1–3, then tap Restore my settings.");
        steps.setPadding(0, v.dp(6), 0, 0);
        card.addView(steps);
        checkReadout = v.body("");
        checkReadout.setPadding(0, v.dp(10), 0, 0);
        card.addView(checkReadout);
        compareButton = v.primary("Compare with Stock", x -> toggleCompare());
        card.addView(compareButton);
        TextView note = v.muted("Good to know: on One UI 9 the Bluetooth tile icon changes without an animation, with or "
                + "without ShadeSwitch; that's Samsung's design. The Wi-Fi and Bluetooth pop-ups have one slower frame "
                + "(about 25–30 ms on a Galaxy S23 Ultra) while Samsung builds the panel; that frame is the same on stock.");
        note.setPadding(0, v.dp(8), 0, 0);
        card.addView(note);
    }

    /** Credits, on both tabs. Required by the upstream NOTICE ("About" section acknowledgement). */
    private void buildAbout(LinearLayout pane) {
        LinearLayout about = v.card(pane, "About and credits");
        about.addView(v.body("ShadeSwitch " + BuildConfig.VERSION_NAME + " is a modified fork of cybr47/ShadeSwitch, "
                + "which builds on Samsung QS Lag Fix (Xposed-Modules-Repo/com.samsung.music.qs.lagfix). "
                + "The original optimisation, raising the media wave's stepX in MultiWaveAreaTrackRenderer, comes from that project."));
        about.addView(v.muted("Added in this fork: animation styles for System UI's view and Compose animations, panel blur and album-art colour modules, structural hook resolution for "
                + "One UI 9 builds, profiling probes, presets, Quick Health Check, benchmark and Hook Inspector. "
                + "Tested on a Galaxy S23 Ultra (One UI 9.0, Android 17). Apache License 2.0; see NOTICE."));
        about.addView(v.muted("Disclaimer: use at your own risk. Rooting, unlocking the bootloader and running Xposed "
                + "modules already carry risk. The developer is not responsible for bricked devices, boot loops, data loss, "
                + "voided warranties, tripped Knox or any other damage. Back up first. Provided \"as is\", without warranty."));
        v.buttons(about,
                v.button("This fork", x -> open("https://github.com/supermegadude/ShadeSwitch")),
                v.button("Upstream", x -> open("https://github.com/cybr47/ShadeSwitch")),
                v.button("Original", x -> open("https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix")));
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Throwable error) {
            android.widget.Toast.makeText(this, url, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- Advanced

    private void buildAdvanced(LinearLayout pane) {
        LinearLayout top = v.card(pane, "Optimisations");
        advancedPreset = v.body("");
        top.addView(advancedPreset);
        master = v.toggle(top, "All optimisations", "Master switch. Off = Stock: Samsung's values are restored live.");
        master.setOnCheckedChangeListener((b, on) -> edit(c -> c.enabled(on)));
        connectionNote = v.muted("");
        top.addView(connectionNote);
        top.addView(v.muted("Grouped by the eight layers of the Quick Settings audit. Each item says what it does, its "
                + "impact, whether you can see the change, and what was measured on a Galaxy S23 Ultra. Items marked "
                + "Not offered were researched and left alone, with the reason."));
        EditText search = new EditText(this);
        search.setHint("Search optimisations (e.g. blur, tile, root)");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable text) {
                searchQuery = text.toString();
                applySearch();
            }
        });
        top.addView(search);
        v.buttons(top, v.button("Reset all to " + Presets.title(Presets.DEFAULT), x -> applyPreset(Presets.DEFAULT)),
                v.button("Expand all", x -> setAllLayers(true)), v.button("Collapse all", x -> setAllLayers(false)));

        for (OptimizationModule.Layer layer : OptimizationModule.Layer.values()) buildLayer(pane, layer);
    }

    private void buildLayer(LinearLayout pane, OptimizationModule.Layer layer) {
        LinearLayout card = v.card(pane, null);
        TextView header = v.title("");
        header.setClickable(true);
        header.setFocusable(true);
        header.setOnClickListener(x -> setLayerOpen(layer, !layerOpen(layer)));
        card.addView(header);
        card.addView(v.muted(layer.scope));
        LinearLayout body = v.column();
        card.addView(body);
        layerCards.put(layer, card);
        layerHeaders.put(layer, header);
        layerBodies.put(layer, body);

        for (OptimizationModule item : OptimizationCatalog.inLayer(layer)) {
            LinearLayout entry = v.column();
            entry.setPadding(0, v.dp(14), 0, 0);
            TextView title = v.body(item.title);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            entry.addView(title);
            TextView badges = v.muted(item.badges());
            badges.setTextColor(getColor(item.kind == OptimizationModule.Kind.NOT_OFFERED ? R.color.muted : R.color.accent));
            entry.addView(badges);
            entry.addView(v.body(item.plainDescription));
            buildControls(entry, item);
            TextView details = v.mono(item.technicalDetails + "\n\nEvidence: " + item.evidence);
            details.setTextSize(11);
            details.setVisibility(View.GONE);
            Button more = v.button("Technical details", x -> details.setVisibility(
                    details.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
            more.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            v.buttons(entry, more);
            entry.addView(details);
            body.addView(entry);
            entryViews.put(item, entry);
        }
        if (!OptimizationCatalog.keys(layer).isEmpty()) {
            v.buttons(body, v.button("Reset category to default", x -> resetLayer(layer)));
        }
        setLayerOpen(layer, layerOpen(layer));
    }

    /** Switches, sliders and status lines for the catalogue items that have them. */
    private void buildControls(LinearLayout entry, OptimizationModule item) {
        switch (item.id) {
            case "media_wave_sampling" -> {
                waveSwitch = v.toggle(entry, "Lighter wave sampling", null);
                waveSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.mediaWave(on)));
                legacyLabel = v.body("");
                entry.addView(legacyLabel);
                legacySeek = v.seek(entry, ModuleConfig.MAX_LEGACY_STEP - ModuleConfig.MIN_LEGACY_STEP);
                legacySeek.setOnSeekBarChangeListener(seekWriter(
                        p -> legacyLabel.setText(legacyText(p + ModuleConfig.MIN_LEGACY_STEP)),
                        p -> c -> c.legacyStep(p + ModuleConfig.MIN_LEGACY_STEP)));
                colorfulLabel = v.body("");
                entry.addView(colorfulLabel);
                colorfulSeek = v.seek(entry, ModuleConfig.MAX_COLORFUL_STEP - ModuleConfig.MIN_COLORFUL_STEP);
                colorfulSeek.setOnSeekBarChangeListener(seekWriter(
                        p -> colorfulLabel.setText(colorfulText(p + ModuleConfig.MIN_COLORFUL_STEP)),
                        p -> c -> c.colorfulStep(p + ModuleConfig.MIN_COLORFUL_STEP)));
                waveStatus = v.muted("");
                entry.addView(waveStatus);
            }
            case "wave_frame_rate" -> {
                waveFpsLabel = v.body("");
                entry.addView(waveFpsLabel);
                waveFpsSeek = v.seek(entry, ModuleConfig.WAVE_FPS_CHOICES.length - 1);
                waveFpsSeek.setOnSeekBarChangeListener(seekWriter(
                        p -> waveFpsLabel.setText(waveFpsText(ModuleConfig.WAVE_FPS_CHOICES[p])),
                        p -> c -> c.waveFps(ModuleConfig.WAVE_FPS_CHOICES[p])));
                waveFpsStatus = v.muted("");
                entry.addView(waveFpsStatus);
            }
            case "album_art_colors" -> {
                colorsSwitch = v.toggle(entry, "Cache artwork colours", null);
                colorsSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.mediaColors(on)));
                colorsStatus = v.muted("");
                entry.addView(colorsStatus);
            }
            case "tile_image_cache" -> {
                tileImagesSwitch = v.toggle(entry, "Reuse decoded tile images", null);
                tileImagesSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.tileImages(on)));
                tileImagesStatus = v.muted("");
                entry.addView(tileImagesStatus);
            }
            case "blur_radius" -> {
                blurSwitch = v.toggle(entry, "Lighter blur", null);
                blurSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.blur(on)));
                blurLabel = v.body("");
                entry.addView(blurLabel);
                blurSeek = v.seek(entry, ModuleConfig.MAX_BLUR_SCALE / 5);
                blurSeek.setOnSeekBarChangeListener(seekWriter(
                        p -> blurLabel.setText(blurText(p * 5)),
                        p -> c -> c.blurScale(p * 5)));
                blurStatus = v.muted("");
                entry.addView(blurStatus);
            }
            case "animation_speed" -> {
                animModeSystem = v.button("System", x -> edit(ModuleConfig.Builder::animSystem));
                animModeFixed = v.button("Fixed length", x -> edit(c -> c.animMode(ModuleConfig.ANIM_FIXED)));
                animModeRelative = v.button("% of system", x -> edit(c -> c.animMode(ModuleConfig.ANIM_RELATIVE)));
                v.buttons(entry, animModeSystem, animModeFixed, animModeRelative);
                animDurationLabel = v.body("");
                entry.addView(animDurationLabel);
                animDurationSeek = v.seek(entry, (ModuleConfig.MAX_ANIM_DURATION - ModuleConfig.MIN_ANIM_DURATION) / 5);
                animDurationSeek.setOnSeekBarChangeListener(seekWriter(
                        p -> animDurationLabel.setText(durationText(ModuleConfig.MIN_ANIM_DURATION + p * 5)),
                        p -> c -> c.animDuration(ModuleConfig.MIN_ANIM_DURATION + p * 5)));
                animLabel = v.body("");
                entry.addView(animLabel);
                animSeek = v.seek(entry, (ModuleConfig.MAX_ANIM_SCALE - ModuleConfig.MIN_ANIM_SCALE) / 5);
                animSeek.setOnSeekBarChangeListener(seekWriter(
                        p -> animLabel.setText(animText(ModuleConfig.MIN_ANIM_SCALE + p * 5)),
                        p -> c -> c.animScale(ModuleConfig.MIN_ANIM_SCALE + p * 5)));
                animStatus = v.muted("");
                entry.addView(animStatus);
            }
            case "goodlock_detection" -> {
                customizerText = v.muted("");
                entry.addView(customizerText);
            }
            case "aot_speed" -> {
                checkButton = v.button("Check", x -> rootCheck());
                compileButton = v.button("Compile (speed)", x -> confirmCompile(true));
                revertButton = v.button("Revert", x -> confirmCompile(false));
                v.buttons(entry, checkButton, compileButton, revertButton);
                systemText = v.mono("");
                entry.addView(systemText);
                SystemTools.State saved = SystemTools.load(this);
                systemText.setText(saved == null ? "Not checked yet. Check reads System UI's state through su (read-only)." : saved.format());
            }
            default -> {
                if (item.kind == OptimizationModule.Kind.MEASUREMENT) {
                    entry.addView(v.muted("Runs while Profiling probes is on (below). Results: Method timings and Hook inspector."));
                }
            }
        }
    }

    private boolean layerOpen(OptimizationModule.Layer layer) {
        boolean byDefault = layer == OptimizationModule.Layer.MEDIA || layer == OptimizationModule.Layer.BLUR
                || layer == OptimizationModule.Layer.ANIMATION;
        return ui.getBoolean("layer_open_" + layer.name(), byDefault);
    }

    private void setLayerOpen(OptimizationModule.Layer layer, boolean open) {
        ui.edit().putBoolean("layer_open_" + layer.name(), open).apply();
        renderLayer(layer, open);
    }

    private void renderLayer(OptimizationModule.Layer layer, boolean open) {
        TextView header = layerHeaders.get(layer);
        LinearLayout body = layerBodies.get(layer);
        if (header == null || body == null) return;
        int items = OptimizationCatalog.inLayer(layer).size();
        header.setText((open ? "▾ " : "▸ ") + layer.heading() + "  (" + items + ")");
        body.setVisibility(open ? View.VISIBLE : View.GONE);
    }

    private void setAllLayers(boolean open) {
        for (OptimizationModule.Layer layer : OptimizationModule.Layer.values()) setLayerOpen(layer, open);
        applySearch();
    }

    /** Hides catalogue entries (and whole layers) that don't match; matching layers open while searching. */
    private void applySearch() {
        boolean searching = !searchQuery.isBlank();
        for (OptimizationModule.Layer layer : OptimizationModule.Layer.values()) {
            int shown = 0;
            for (OptimizationModule item : OptimizationCatalog.inLayer(layer)) {
                View view = entryViews.get(item);
                boolean match = item.matches(searchQuery);
                if (view != null) view.setVisibility(match ? View.VISIBLE : View.GONE);
                if (match) shown++;
            }
            LinearLayout card = layerCards.get(layer);
            if (card != null) card.setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
            renderLayer(layer, searching ? shown > 0 : layerOpen(layer));
        }
    }

    private void resetLayer(OptimizationModule.Layer layer) {
        ModuleConfig next = OptimizationCatalog.resetLayer(layer, lastConfig);
        lastConfig = next;
        renderControls(next);
        io(() -> store.apply(next));
        toast(layer.title + ": back to " + Presets.title(Presets.DEFAULT));
    }

    // ---------------------------------------------------------------- Layer 7 root tools

    private void setRootButtons(boolean enabled) {
        for (Button b : new Button[] {checkButton, compileButton, revertButton}) if (b != null) b.setEnabled(enabled);
    }

    private void rootCheck() {
        setRootButtons(false);
        systemText.setText("Checking through su…");
        ModuleApp.IO.execute(() -> {
            SystemTools.State state = SystemTools.check(this);
            main.post(() -> {
                setRootButtons(true);
                systemText.setText(state.format());
                refresh();
            });
        });
    }

    private void confirmCompile(boolean speed) {
        String message = speed
                ? "Compiles all of System UI to machine code (cmd package compile -m speed -f com.android.systemui). "
                        + "Takes up to a minute, uses a little more storage, and applies after System UI restarts. "
                        + "Expect a small or no change on the shade's hot path, which Samsung's default already compiles. "
                        + "Needs root. Revert any time."
                : "Returns System UI to Samsung's default compilation (speed-profile, from usage profiles). "
                        + "Applies after System UI restarts. Needs root.";
        new AlertDialog.Builder(this)
                .setTitle(speed ? "Compile System UI (speed)?" : "Revert to Samsung's default?")
                .setMessage(message)
                .setPositiveButton(speed ? "Compile" : "Revert", (d, w) -> {
                    setRootButtons(false);
                    systemText.setText((speed ? "Compiling" : "Reverting") + " System UI… this can take a minute.");
                    ModuleApp.IO.execute(() -> {
                        String error = SystemTools.compile(speed);
                        SystemTools.State state = error == null ? SystemTools.check(this) : null;
                        main.post(() -> {
                            setRootButtons(true);
                            if (error != null) {
                                systemText.setText("Failed: " + error);
                                return;
                            }
                            systemText.setText(state.format() + "\n\nDone. Restart System UI to load the new code.");
                            confirmRestart();
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void buildDiagnostics(LinearLayout pane) {
        LinearLayout logging = v.card(pane, "Profiling and logging");
        profilingSwitch = v.toggle(logging, "Profiling probes",
                "Times shade frames and key System UI methods. Hooks only while on; adds a few µs per call.");
        profilingSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.profiling(on)));
        verboseSwitch = v.toggle(logging, "Verbose logging", "Debug lines in the System UI log, for the modules ticked below (none ticked = all).");
        verboseSwitch.setOnCheckedChangeListener((b, on) -> edit(c -> c.verbose(on)));
        for (String module : HookTargets.LOGGABLE_MODULES) {
            CheckBox box = new CheckBox(this);
            box.setText(HookTargets.moduleLabel(module));
            box.setOnCheckedChangeListener((b, on) -> {
                if (binding) return;
                edit(c -> c.verboseModules(checkedModules()));
            });
            logModules.put(module, box);
            logging.addView(box);
        }

        LinearLayout bench = v.card(pane, "Shade benchmark (before / after)");
        bench.addView(v.muted("Measures real pull-downs: frame intervals, dropped frames and the UI-thread work per shade frame with optimisations off, then on. You pull the shade; the app switches settings between steps."));
        benchText = v.body("");
        benchText.setPadding(0, v.dp(6), 0, 0);
        bench.addView(benchText);
        benchStart = v.button("Start", x -> benchStart());
        benchNext = v.button("Next", x -> benchNext());
        benchCancel = v.button("Cancel", x -> benchCancel());
        v.buttons(bench, benchStart, benchNext, benchCancel);
        shadeText = v.mono("");
        shadeText.setPadding(0, v.dp(8), 0, 0);
        bench.addView(shadeText);

        LinearLayout timings = v.card(pane, "Method timings");
        timings.addView(v.muted("Per-call time of each probed method, split by whether optimisations were on."));
        timingsText = v.mono("");
        timings.addView(timingsText);

        LinearLayout inspector = v.card(pane, "Hook inspector");
        inspector.addView(v.muted("✓ attached · – not on this build · ✗ failed · · waiting (profiling probes attach only while profiling is on)"));
        inspectorText = v.mono("");
        inspector.addView(inspectorText);

        LinearLayout logs = v.card(pane, "System UI log");
        logsText = v.mono("");
        logs.addView(logsText);
        v.buttons(logs, v.button("View all", x -> showLogs()), v.button("Copy", x -> copy(reportText())),
                v.button("Export", x -> shareReport()));
        v.buttons(logs, v.button("Reset counters and log", x -> io(store::resetCounters)));

        LinearLayout device = v.card(pane, "Device");
        deviceText = v.mono("");
        device.addView(deviceText);
        buildAbout(pane);
    }

    // ================================================================ data

    /** Collects framework + report + config off the main thread, then renders. */
    private void refresh() {
        ModuleApp.IO.execute(() -> {
            Diagnostics.FrameworkInfo fw = Diagnostics.framework();
            StatusStore.Report report = StatusStore.load(this);
            ModuleConfig config = store.load();
            StatusEvaluator.Input input = Diagnostics.input(fw, report, config);
            SystemTools.fill(input, this);
            StatusEvaluator.Verdict verdict = StatusEvaluator.evaluate(input);
            String device = Diagnostics.deviceInfo(this, report, fw);
            List<String> customizers = input.samsungCustomizers;
            float scale = Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, Float.NaN);
            main.post(() -> {
                phoneScale = scale;
                render(fw, report, config, verdict, device);
                if (customizerText != null) customizerText.setText(customizers.isEmpty()
                        ? "None of QuickStar, Theme Park or Good Lock is installed."
                        : "Installed: " + String.join(", ", customizers) + ". Keep their panel settings the same between benchmark runs.");
            });
        });
    }

    private void render(Diagnostics.FrameworkInfo fw, StatusStore.Report report, ModuleConfig config,
                        StatusEvaluator.Verdict verdict, String device) {
        if (isDestroyed()) return;
        lastFramework = fw;
        lastReport = report;
        lastConfig = config;
        lastVerdict = verdict;

        renderBanner(verdict);
        renderControls(config);
        connectionNote.setText(fw.bound
                ? "Changes apply live to System UI."
                : "Not connected to LSPosed/Vector. Changes are saved here and pushed once the module is enabled.");
        String hooks = Diagnostics.hooksText(report);
        inspectorText.setText(hooks);
        waveStatus.setText(moduleStatus(report, HookTargets.WAVE_HOOKS));
        blurStatus.setText(moduleStatus(report, List.of(HookTargets.BLUR_RADIUS)) + extraLine(report, "Panel blur"));
        colorsStatus.setText(moduleStatus(report, List.of(HookTargets.MEDIA_COLOR_CACHE)) + extraLine(report, "Album-art"));
        tileImagesStatus.setText(moduleStatus(report, List.of(HookTargets.TILE_IMAGE_CACHE)) + extraLine(report, "QuickStar tile images"));
        waveFpsStatus.setText(moduleStatus(report, HookTargets.WAVE_RATE_HOOKS) + extraLine(report, "Wave frame rate"));
        animStatus.setText(moduleStatus(report, HookTargets.ANIM_HOOKS) + extraLine(report, "Animation duration"));
        checkReadout.setText(animationReadout(report));
        shadeText.setText(Diagnostics.shadeText(report));
        timingsText.setText(Diagnostics.timingsText(report));
        renderBench(report);
        basicDevice.setText(device);
        deviceText.setText(device);
        List<String> logs = report == null ? List.of() : report.logs();
        logsText.setText(logs.isEmpty() ? "No log lines yet."
                : String.join("\n", logs.subList(Math.max(0, logs.size() - PREVIEW_LOG_LINES), logs.size())));
    }

    private void renderBanner(StatusEvaluator.Verdict verdict) {
        int color = getColor(switch (verdict.level) {
            case ACTIVE -> R.color.ok;
            case PARTIAL, RESTART_REQUIRED -> R.color.warn;
            case INACTIVE -> R.color.bad;
        });
        String state = switch (verdict.level) {
            case ACTIVE -> "● Active";
            case PARTIAL -> "● Active with warnings";
            case RESTART_REQUIRED -> "● System UI restart required";
            case INACTIVE -> "● Inactive";
        };
        bannerTitle.setText(state);
        bannerTitle.setTextColor(color);
        String headline = verdict.headline;
        int colon = headline.indexOf(": ");
        if (colon > 0 && verdict.level == StatusEvaluator.Level.ACTIVE) headline = headline.substring(colon + 2);
        headline = Character.toUpperCase(headline.charAt(0)) + headline.substring(1);
        StringBuilder detail = new StringBuilder(headline);
        for (StatusEvaluator.Check check : verdict.checks) {
            if (check.result == StatusEvaluator.Result.FAIL || check.result == StatusEvaluator.Result.WARN) {
                detail.append('\n').append(check);
            }
        }
        bannerDetail.setText(detail);
        restartButton.setVisibility(verdict.level == StatusEvaluator.Level.RESTART_REQUIRED ? View.VISIBLE : View.GONE);
    }

    private void renderControls(ModuleConfig config) {
        String preset = Presets.match(config);
        presetHeader.setText("Choose a preset · current: " + Presets.title(preset));
        for (Map.Entry<String, LinearLayout> entry : presetCards.entrySet()) {
            entry.getValue().setBackgroundResource(entry.getKey().equals(preset)
                    ? R.drawable.card_selected : R.drawable.card_background);
        }
        renderAnimationStyle(config);
        compareButton.setText(comparing() ? "Restore my settings" : "Compare with Stock");
        advancedPreset.setText("Preset: " + Presets.title(preset)
                + (Presets.CUSTOM.equals(preset) ? " (your own mix; pick a preset in Simple to replace it)" : ""));

        binding = true;
        master.setChecked(config.enabled);
        waveSwitch.setChecked(config.mediaWave);
        blurSwitch.setChecked(config.blur);
        colorsSwitch.setChecked(config.mediaColors);
        tileImagesSwitch.setChecked(config.tileImages);
        verboseSwitch.setChecked(config.verbose);
        profilingSwitch.setChecked(config.profiling);
        legacySeek.setProgress(config.legacyStep - ModuleConfig.MIN_LEGACY_STEP);
        colorfulSeek.setProgress(config.colorfulStep - ModuleConfig.MIN_COLORFUL_STEP);
        blurSeek.setProgress(config.blurScale / 5);
        waveFpsSeek.setProgress(waveFpsIndex(config.waveFps));
        animSeek.setProgress((config.animScale - ModuleConfig.MIN_ANIM_SCALE) / 5);
        animDurationSeek.setProgress((config.animDuration - ModuleConfig.MIN_ANIM_DURATION) / 5);
        for (Map.Entry<String, CheckBox> entry : logModules.entrySet()) {
            entry.getValue().setChecked(config.verboseModules.contains(entry.getKey()));
            entry.getValue().setEnabled(config.verbose);
        }
        binding = false;

        for (View control : List.of(waveSwitch, blurSwitch, colorsSwitch, tileImagesSwitch, legacySeek, colorfulSeek, blurSeek, waveFpsSeek, animSeek,
                animDurationSeek, animModeSystem, animModeFixed, animModeRelative)) {
            control.setEnabled(config.enabled);
        }
        legacySeek.setEnabled(config.enabled && config.mediaWave);
        colorfulSeek.setEnabled(config.enabled && config.mediaWave);
        blurSeek.setEnabled(config.enabled && config.blur);
        legacyLabel.setText(legacyText(config.legacyStep));
        colorfulLabel.setText(colorfulText(config.colorfulStep));
        blurLabel.setText(blurText(config.blurScale));
        waveFpsLabel.setText(waveFpsText(config.waveFps));
        animLabel.setText(animText(config.animScale));
        animDurationLabel.setText(durationText(config.animDuration));
        boolean fixed = ModuleConfig.ANIM_FIXED.equals(config.animMode);
        boolean relative = ModuleConfig.ANIM_RELATIVE.equals(config.animMode);
        animDurationLabel.setVisibility(fixed ? View.VISIBLE : View.GONE);
        animDurationSeek.setVisibility(fixed ? View.VISIBLE : View.GONE);
        animLabel.setVisibility(relative ? View.VISIBLE : View.GONE);
        animSeek.setVisibility(relative ? View.VISIBLE : View.GONE);
        styleChoice(animModeSystem, !fixed && !relative);
        styleChoice(animModeFixed, fixed);
        styleChoice(animModeRelative, relative);
    }

    private void styleChoice(Button button, boolean selected) {
        button.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        button.setBackgroundResource(selected ? R.drawable.option_selected : R.drawable.option_background);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
        params.rightMargin = v.dp(4);
    }

    private void renderAnimationStyle(ModuleConfig config) {
        AnimationPolicy.Style style = config.enabled ? AnimationPolicy.style(config) : AnimationPolicy.Style.SYSTEM;
        for (Map.Entry<AnimationPolicy.Style, LinearLayout> entry : animOptions.entrySet()) {
            entry.getValue().setBackgroundResource(entry.getKey() == style
                    ? R.drawable.option_selected : R.drawable.option_background);
        }
        StringBuilder note = new StringBuilder();
        if (!Float.isNaN(phoneScale)) {
            note.append("Your phone-wide setting (Developer options → Animator duration scale): ")
                    .append(scaleText(phoneScale)).append('.');
            if (style == AnimationPolicy.Style.SYSTEM && phoneScale > 0 && phoneScale < 1) {
                note.append(" Quick Settings animations play at ").append(Math.round(phoneScale * 100))
                        .append("% of Samsung's length, which can look rushed. Native restores the full length.");
            } else if (phoneScale == 0) {
                note.append(" Animations are off phone-wide, so ShadeSwitch leaves them off.");
            } else if (ModuleConfig.ANIM_FIXED.equals(config.animMode)
                    && config.animDuration < ModuleConfig.NATIVE_ANIM_DURATION
                    && phoneScale < config.animDuration / 100f) {
                note.append(" That is already quicker than ").append(AnimationPolicy.multiplier(config.animDuration))
                        .append(", so System UI keeps ").append(scaleText(phoneScale)).append('.');
            }
        }
        if (!config.enabled) {
            note.append(note.length() > 0 ? "\n" : "").append("ShadeSwitch is off (Stock / Safe Mode). Picking a style turns it back on.");
        } else if (style == AnimationPolicy.Style.CUSTOM) {
            note.append(note.length() > 0 ? "\n" : "").append("Custom timing from Advanced: ")
                    .append(AnimationPolicy.describe(config)).append('.');
        }
        animStyleNote.setText(note);
    }

    private static String scaleText(float scale) {
        return String.format(java.util.Locale.US, scale == Math.round(scale * 10) / 10f ? "%.1fx" : "%.2fx", scale);
    }

    /** What System UI reports for both animation clocks, for the lag check card. */
    private String animationReadout(StatusStore.Report report) {
        JSONObject anim = report == null ? null : report.extras(HookTargets.MOD_ANIMATION);
        if (anim == null) return "Live timing: waiting for System UI (is the module enabled and System UI restarted?)";
        double phone = anim.optDouble("system_scale", -1);
        double views = anim.optDouble("effective_scale", -1);
        double compose = anim.optDouble("compose_scale", -1);
        StringBuilder sb = new StringBuilder("Live timing in System UI\n");
        sb.append("•  Phone-wide setting: ").append(phone >= 0 ? scaleText((float) phone) : "unknown").append('\n');
        sb.append("•  Panel views: ").append(views >= 0 ? scaleText((float) views) : "unknown").append('\n');
        sb.append("•  Compose panel and tiles: ").append(compose >= 0 ? scaleText((float) compose) : "pull down Quick Settings once");
        return sb.toString();
    }

    private static int waveFpsIndex(int fps) {
        int best = 0;
        for (int i = 0; i < ModuleConfig.WAVE_FPS_CHOICES.length; i++) {
            int choice = ModuleConfig.WAVE_FPS_CHOICES[i];
            if (choice == fps) return i;
            if (fps > 0 && choice > 0 && Math.abs(choice - fps) < Math.abs(ModuleConfig.WAVE_FPS_CHOICES[best] - fps)) best = i;
        }
        return fps <= 0 ? 0 : best;
    }

    private static String waveFpsText(int fps) {
        return fps <= 0 ? "Wave redraws: every display frame (stock)"
                : "Wave redraws: at most " + fps + " fps  (on 120 Hz: every " + Math.max(1, Math.round(120f / fps)) + " frames)";
    }

    private static String durationText(int percent) {
        return "Animation length: " + AnimationPolicy.multiplier(percent) + " of Samsung's design"
                + (percent >= ModuleConfig.NATIVE_ANIM_DURATION ? " (native)" : ", or your phone-wide speed if quicker");
    }

    private static String animText(int percent) {
        return "Animation duration: " + percent + "% of the system setting" + (percent >= 100 ? " (stock)" : "");
    }

    private static String legacyText(int step) {
        return "Legacy wave step: " + step + "  (stock " + ModuleConfig.STOCK_STEP + ")";
    }

    private static String colorfulText(int step) {
        return "Colourful wave step: " + step + "  (stock " + ModuleConfig.STOCK_STEP + ", max 8)";
    }

    private static String blurText(int percent) {
        return "Blur radius: " + percent + "% of stock";
    }

    private static String moduleStatus(StatusStore.Report report, List<String> ids) {
        if (report == null) return "Hook status: waiting for System UI";
        int attached = 0;
        long calls = 0;
        long applied = 0;
        for (String id : ids) {
            JSONObject h = report.hook(id);
            if (h == null) continue;
            if (Contract.STATUS_ATTACHED.equals(h.optString(Contract.H_STATUS))) attached++;
            calls += h.optLong(Contract.H_HITS);
            applied += h.optLong(Contract.H_APPLIED);
        }
        if (attached == 0) return "Hook status: not available on this System UI build";
        return "Hook status: " + attached + "/" + ids.size() + " attached · " + calls + " calls · " + applied + " applied";
    }

    private static String extraLine(StatusStore.Report report, String prefix) {
        for (String line : Diagnostics.extrasText(report).split("\n")) {
            if (line.startsWith(prefix)) return "\n" + line;
        }
        return "";
    }

    private Set<String> checkedModules() {
        Set<String> modules = new LinkedHashSet<>();
        for (Map.Entry<String, CheckBox> entry : logModules.entrySet()) {
            if (entry.getValue().isChecked()) modules.add(entry.getKey());
        }
        return modules.size() == logModules.size() ? Set.of() : modules;
    }

    // ================================================================ actions

    /** Advanced edit: applied on top of the latest config; the preset indicator follows. */
    private void edit(UnaryOperator<ModuleConfig.Builder> change) {
        if (binding) return;
        commit(change.apply(lastConfig.toBuilder()).build());
    }

    private void applyPreset(String presetId) {
        commit(Presets.apply(presetId, lastConfig));
        toast(Presets.title(presetId) + " applied");
    }

    private void setAnimStyle(AnimChoice choice) {
        commit(choice.change().apply(lastConfig.toBuilder().enabled(true)).build());
        toast("Animation style: " + choice.title().replace("  ·  ", " "));
    }

    /** A choice the user made: it replaces any pending "Compare with Stock". */
    private void commit(ModuleConfig next) {
        ui.edit().remove(KEY_COMPARE_RESTORE).apply();
        lastConfig = next;
        renderControls(next);
        io(() -> store.apply(next));
    }

    private boolean comparing() {
        return ui.contains(KEY_COMPARE_RESTORE);
    }

    private void toggleCompare() {
        if (comparing()) {
            ModuleConfig restore = savedConfig(KEY_COMPARE_RESTORE);
            commit(restore);
            toast("Your settings are back");
            return;
        }
        if (!lastConfig.enabled) {
            toast("ShadeSwitch is already off (Stock). Pick a preset first, then compare.");
            return;
        }
        ModuleConfig restore = lastConfig;
        ModuleConfig stock = restore.toBuilder().enabled(false).build();
        ui.edit().putString(KEY_COMPARE_RESTORE, new JSONObject(restore.toMap()).toString()).apply();
        lastConfig = stock;
        renderControls(stock);
        io(() -> store.apply(stock));
        toast("Stock for now. Try the steps again, then tap Restore my settings.");
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface Change {
        UnaryOperator<ModuleConfig.Builder> of(int progress);
    }

    private SeekBar.OnSeekBarChangeListener seekWriter(IntConsumer label, Change change) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) label.accept(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                edit(change.of(bar.getProgress()));
            }
        };
    }

    private interface Write {
        boolean run();
    }

    /** Runs a config write off the main thread and tells the user if SystemUI won't see it yet. */
    private void io(Write write) {
        ModuleApp.IO.execute(() -> {
            boolean delivered = write.run();
            main.post(() -> {
                if (!delivered) toast("Saved locally. LSPosed/Vector service not connected");
                refresh();
            });
        });
    }

    private void ping(boolean announce) {
        ModuleApp.IO.execute(() -> {
            long nonce = store.ping();
            if (announce) main.post(() -> toast(nonce > 0 ? "Asked System UI for a fresh report"
                    : "Service not connected; showing last known state"));
            main.post(this::refresh);
        });
    }

    private void confirmRestart() {
        new AlertDialog.Builder(this)
                .setTitle("Restart System UI?")
                .setMessage("The status bar and navigation restart (the screen flickers for a second or two). Needs root; approve the su prompt. Without root, reboot the phone instead.")
                .setPositiveButton("Restart", (d, w) -> ModuleApp.IO.execute(() -> {
                    String error = RootShell.restartSystemUi();
                    main.post(() -> toast(error == null ? "System UI restarting…" : "Couldn't restart: " + error + ". Reboot instead."));
                    if (error == null) main.postDelayed(() -> ping(false), 6_000);
                }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- health check

    /**
     * Framework, scope and load checks; a ping round trip (app → remote prefs → System UI listener
     * → provider → app); settings echo; per-module hook attachment.
     */
    private void runHealthCheck() {
        if (!healthRunning.compareAndSet(false, true)) return;
        healthButton.setEnabled(false);
        healthSummary.setText("Checking…");
        healthList.removeAllViews();
        ModuleApp.IO.execute(() -> {
            StatusEvaluator.Verdict verdict;
            try {
                Diagnostics.FrameworkInfo fw = Diagnostics.framework();
                ModuleConfig config = store.load();
                long start = System.currentTimeMillis();
                long nonce = store.ping();
                StatusStore.Report report = null;
                long roundTrip = -1;
                if (nonce > 0) {
                    while (System.currentTimeMillis() - start < HEALTH_TIMEOUT_MS) {
                        report = StatusStore.load(this);
                        if (report != null && report.pingNonce() == nonce) {
                            roundTrip = System.currentTimeMillis() - start;
                            break;
                        }
                        Thread.sleep(150);
                    }
                }
                if (report == null) report = StatusStore.load(this);
                StatusEvaluator.Input in = Diagnostics.input(fw, report, config);
                SystemTools.fill(in, this);
                in.pingAttempted = true;
                in.pingRoundTripMs = roundTrip;
                in.pingTimeoutMs = HEALTH_TIMEOUT_MS;
                if (roundTrip < 0) in.reportConfig = null; // an old report says nothing about current settings
                verdict = StatusEvaluator.evaluate(in);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                verdict = null;
            } catch (Throwable error) {
                verdict = null;
                main.post(() -> healthSummary.setText("Health check crashed: " + error));
            } finally {
                healthRunning.set(false);
            }
            StatusEvaluator.Verdict result = verdict;
            main.post(() -> {
                healthButton.setEnabled(true);
                refresh();
                if (result == null || isDestroyed()) return;
                renderHealth(result);
            });
        });
    }

    private void renderHealth(StatusEvaluator.Verdict verdict) {
        int pass = verdict.count(StatusEvaluator.Result.PASS);
        int warn = verdict.count(StatusEvaluator.Result.WARN);
        int fail = verdict.count(StatusEvaluator.Result.FAIL);
        String overall = fail > 0 ? "Fail" : warn > 0 ? "Pass with warnings" : "Pass";
        healthSummary.setText(overall + " · " + pass + " passed, " + warn + " warnings, " + fail + " failed");
        healthSummary.setTextColor(getColor(fail > 0 ? R.color.bad : warn > 0 ? R.color.warn : R.color.ok));
        healthList.removeAllViews();
        for (StatusEvaluator.Check check : verdict.checks) {
            TextView line = v.body(check.toString());
            line.setPadding(0, v.dp(4), 0, 0);
            switch (check.result) {
                case PASS -> line.setTextColor(getColor(R.color.ok));
                case WARN -> line.setTextColor(getColor(R.color.warn));
                case FAIL -> line.setTextColor(getColor(R.color.bad));
                case INFO -> line.setTextColor(getColor(R.color.muted));
            }
            healthList.addView(line);
        }
        Button copyButton = v.button("Copy result", x -> copy(verdict.format()));
        v.buttons(healthList, copyButton);
    }

    // ---------------------------------------------------------------- benchmark

    private Phase phase() {
        try {
            return Phase.valueOf(ui.getString(KEY_BENCH_PHASE, Phase.IDLE.name()));
        } catch (IllegalArgumentException unknown) {
            return Phase.IDLE;
        }
    }

    private ModuleConfig benchRestore() {
        return savedConfig(KEY_BENCH_RESTORE);
    }

    /** A config saved as JSON in the ui prefs, or the current one if none/broken. */
    private ModuleConfig savedConfig(String prefKey) {
        try {
            JSONObject json = new JSONObject(ui.getString(prefKey, "{}"));
            Map<String, Object> map = new LinkedHashMap<>();
            for (java.util.Iterator<String> it = json.keys(); it.hasNext(); ) {
                String key = it.next();
                map.put(key, json.get(key));
            }
            return map.isEmpty() ? lastConfig : ModuleConfig.from(map);
        } catch (Exception broken) {
            return lastConfig;
        }
    }

    private void setPhase(Phase phase) {
        ui.edit().putString(KEY_BENCH_PHASE, phase.name()).apply();
        renderBench(lastReport);
    }

    private void benchStart() {
        ModuleConfig restore = lastConfig;
        ui.edit().putString(KEY_BENCH_RESTORE, new JSONObject(restore.toMap()).toString()).apply();
        ModuleConfig baseline = restore.toBuilder().enabled(false).profiling(true).build();
        lastConfig = baseline;
        renderControls(baseline);
        io(() -> store.apply(baseline) & store.resetCounters());
        setPhase(Phase.BASELINE);
    }

    private void benchNext() {
        Phase phase = phase();
        ModuleConfig restore = benchRestore();
        if (phase == Phase.BASELINE) {
            ModuleConfig target = restore.enabled ? restore : Presets.apply(Presets.DEFAULT, restore);
            ModuleConfig optimized = target.toBuilder().profiling(true).build();
            lastConfig = optimized;
            renderControls(optimized);
            io(() -> store.apply(optimized));
            setPhase(Phase.OPTIMIZED);
        } else if (phase == Phase.OPTIMIZED) {
            ModuleConfig finished = (restore.enabled ? restore : Presets.apply(Presets.DEFAULT, restore))
                    .toBuilder().profiling(restore.profiling).build();
            lastConfig = finished;
            renderControls(finished);
            io(() -> store.apply(finished));
            setPhase(Phase.DONE);
            ping(false);
        }
    }

    private void benchCancel() {
        Phase phase = phase();
        if (phase == Phase.BASELINE || phase == Phase.OPTIMIZED) {
            ModuleConfig restore = benchRestore();
            lastConfig = restore;
            renderControls(restore);
            io(() -> store.apply(restore));
        }
        setPhase(Phase.IDLE);
    }

    private void renderBench(StatusStore.Report report) {
        Phase phase = phase();
        JSONObject off = report == null ? null : report.shade(false);
        JSONObject on = report == null ? null : report.shade(true);
        long offPulls = off == null ? 0 : off.optLong(Contract.SH_SESSIONS);
        long onPulls = on == null ? 0 : on.optLong(Contract.SH_SESSIONS);
        switch (phase) {
            case IDLE -> {
                benchText.setText("Tap Start. Optimisations switch off and profiling switches on; counters are reset.");
                benchStart.setText("Start");
                benchNext.setEnabled(false);
                benchCancel.setEnabled(false);
            }
            case BASELINE -> {
                benchText.setText("Step 1 of 2 · optimisations OFF\nPull Quick Settings fully down and back up "
                        + BENCH_PULLS + " times, then tap Next.\nRecorded: " + offPulls + " pull-downs"
                        + (offPulls >= BENCH_PULLS ? " ✓" : "") + "  (updates every few seconds)");
                benchNext.setEnabled(true);
                benchCancel.setEnabled(true);
            }
            case OPTIMIZED -> {
                benchText.setText("Step 2 of 2 · optimisations ON\nPull Quick Settings down and up "
                        + BENCH_PULLS + " more times the same way, then tap Next for results.\nRecorded: "
                        + onPulls + " pull-downs" + (onPulls >= BENCH_PULLS ? " ✓" : ""));
                benchNext.setEnabled(true);
                benchCancel.setEnabled(true);
            }
            case DONE -> {
                benchText.setText("Done. Settings restored. Results below compare the two runs; tap Start to run again.\n"
                        + "Media playing during both runs makes the wave comparison meaningful.");
                benchStart.setText("Run again");
                benchNext.setEnabled(false);
                benchCancel.setEnabled(true);
                benchCancel.setText("Clear");
            }
        }
        if (phase != Phase.DONE) benchCancel.setText("Cancel");
        benchStart.setEnabled(phase == Phase.IDLE || phase == Phase.DONE);
    }

    // ---------------------------------------------------------------- logs and export

    private String reportText() {
        StatusEvaluator.Verdict verdict = lastVerdict != null ? lastVerdict
                : StatusEvaluator.evaluate(Diagnostics.input(lastFramework, lastReport, lastConfig));
        SystemTools.State system = SystemTools.load(this);
        return Diagnostics.fullReport(this, lastFramework, lastReport, lastConfig, verdict)
                + (system == null ? "" : "\n\nSystem UI process (last root check)\n" + system.format());
    }

    private void showLogs() {
        List<String> logs = lastReport == null ? List.of() : lastReport.logs();
        TextView view = v.mono(logs.isEmpty() ? "No log lines yet." : String.join("\n", logs));
        view.setTextSize(11);
        int pad = v.dp(16);
        view.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        new AlertDialog.Builder(this)
                .setTitle("System UI log (" + logs.size() + " lines)")
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton("Export", (d, w) -> shareReport())
                .show();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void copy(String text) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("ShadeSwitch diagnostics", text));
        toast("Copied");
    }

    private void shareReport() {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "ShadeSwitch diagnostics")
                .putExtra(Intent.EXTRA_TEXT, reportText());
        startActivity(Intent.createChooser(send, "Export diagnostics"));
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
