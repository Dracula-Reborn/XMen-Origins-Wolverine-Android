package com.x360android.port;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

public class LauncherActivity extends Activity {
    private static final int REQ_IMPORT_TREE = 1001;
    private static final int REQ_IMPORT_ZIP = 1002;
    private static final int REQ_IMPORT_FILES = 1003;

    private File dataDir;
    private File settingsFile;
    private Properties props = new Properties();

    private TextView statusBadge;
    private TextView cacheInfoView;
    private CheckBox cbCache;
    private CheckBox cbSwipeCam;
    private CheckBox cbInvertY;
    private CheckBox cbOnScreenControls;
    private CheckBox cbAutoHideTouch;
    private CheckBox cbSwapAbxy;
    private TextView gamepadStatusView;
    private TextView opLblView;
    private SeekBar opBarView;
    private UniversalGamepadManager gamepadProbe;

    private CheckBox cbDistortion;
    private CheckBox cbMotionBlur;
    private CheckBox cbDof;
    private CheckBox cbBloom;
    private int selectedShadowRes = 256;
    private int selectedDetailMode = 1;
    private Button[] shadowBtns = new Button[3];
    private Button[] detailBtns = new Button[2];
    private Button[] presetBtns = new Button[3];
    private TextView ue3StatusView;
    private boolean updatingUe3Ui = false;

    private TextView advToggle;
    private LinearLayout advPanel;
    private boolean advExpanded = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window win = getWindow();
        win.setStatusBarColor(WolverineTheme.BG_OBSIDIAN);
        win.setNavigationBarColor(WolverineTheme.BG_OBSIDIAN);

        dataDir = getExternalFilesDir(null);
        if (dataDir == null) dataDir = getFilesDir();
        dataDir.mkdirs();
        settingsFile = new File(dataDir, "settings.properties");
        loadOrSeedSettings();
        WolverineTheme.seedShaderCacheIfNeeded(this, dataDir);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(WolverineTheme.BG_OBSIDIAN);
        scroll.setClipToPadding(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final int pad = WolverineTheme.dp(this, 16);
        final int baseTop = WolverineTheme.dp(this, 14);
        final int baseBottom = WolverineTheme.dp(this, 22);
        root.setPadding(pad, baseTop, pad, baseBottom);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset;
            int bottomInset;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                topInset = sys.top;
                bottomInset = sys.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            scroll.setPadding(0, topInset, 0, bottomInset);
            return insets;
        });
        scroll.addView(root);

        // === COMPACT HEADER ===
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackground(WolverineTheme.makeCardDrawable(
                this, Color.parseColor("#250A10"), WolverineTheme.SURFACE_CARD,
                WolverineTheme.CRIMSON, 14f));
        int hPad = WolverineTheme.dp(this, 14);
        header.setPadding(hPad, WolverineTheme.dp(this, 12), hPad, WolverineTheme.dp(this, 12));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                WolverineTheme.dp(this, 52), WolverineTheme.dp(this, 52));
        ilp.rightMargin = WolverineTheme.dp(this, 12);
        icon.setLayoutParams(ilp);
        header.addView(icon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("WOLVERINE");
        title.setTextSize(19f);
        title.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        title.setTextColor(WolverineTheme.TEXT_PRIMARY);
        titleCol.addView(title);

        TextView sub = new TextView(this);
        sub.setText("X-MEN ORIGINS  •  VULKAN 60 FPS");
        sub.setTextSize(10.5f);
        sub.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sub.setTextColor(WolverineTheme.CRIMSON_BRIGHT);
        titleCol.addView(sub);
        header.addView(titleCol);

        statusBadge = new TextView(this);
        statusBadge.setTextSize(10.5f);
        statusBadge.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        statusBadge.setPadding(WolverineTheme.dp(this, 10), WolverineTheme.dp(this, 5),
                WolverineTheme.dp(this, 10), WolverineTheme.dp(this, 5));
        header.addView(statusBadge);
        root.addView(header);

        // === HERO ACTIONS ===
        Button playBtn = new Button(this);
        playBtn.setText("PLAY WOLVERINE");
        playBtn.setTextSize(16f);
        playBtn.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        playBtn.setTextColor(Color.WHITE);
        playBtn.setBackground(WolverineTheme.makePrimaryButtonDrawable(this));
        playBtn.setGravity(Gravity.CENTER);
        playBtn.setPadding(0, WolverineTheme.dp(this, 13), 0, WolverineTheme.dp(this, 13));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = WolverineTheme.dp(this, 12);
        playBtn.setLayoutParams(plp);
        playBtn.setOnClickListener(v -> onPlayClicked());
        root.addView(playBtn);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = WolverineTheme.dp(this, 10);
        actionRow.setLayoutParams(arlp);

        Button importBtn = new Button(this);
        importBtn.setText("IMPORT FILES");
        importBtn.setTextSize(12.5f);
        importBtn.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        importBtn.setTextColor(WolverineTheme.ADAMANTIUM);
        importBtn.setBackground(WolverineTheme.makeSecondaryButtonDrawable(this, WolverineTheme.STEEL_BORDER));
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        iblp.rightMargin = WolverineTheme.dp(this, 6);
        importBtn.setLayoutParams(iblp);
        importBtn.setOnClickListener(v -> showImportOptionsDialog());
        actionRow.addView(importBtn);

        Button controlsBtn = new Button(this);
        controlsBtn.setText("CONTROLS");
        controlsBtn.setTextSize(12.5f);
        controlsBtn.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        controlsBtn.setTextColor(WolverineTheme.AMBER_CLAW);
        controlsBtn.setBackground(WolverineTheme.makeSecondaryButtonDrawable(this, WolverineTheme.AMBER_CLAW));
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cblp.leftMargin = WolverineTheme.dp(this, 6);
        controlsBtn.setLayoutParams(cblp);
        controlsBtn.setOnClickListener(v -> {
            commitSettings();
            startActivity(new Intent(this, ControlsEditorActivity.class));
        });
        actionRow.addView(controlsBtn);
        root.addView(actionRow);

        // === ESSENTIAL CONTROLS CARD ===
        LinearLayout mainCard = makeCard();
        root.addView(mainCard);

        TextView profLbl = makeLabel("PERFORMANCE PROFILE", WolverineTheme.ADAMANTIUM);
        mainCard.addView(profLbl);

        Ue3ConfigPatcher.GraphicsOptions initUe3 = Ue3ConfigPatcher.fromProperties(props);
        selectedShadowRes = initUe3.maxShadowResolution;
        selectedDetailMode = initUe3.detailMode;

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        prlp.topMargin = WolverineTheme.dp(this, 6);
        prlp.bottomMargin = WolverineTheme.dp(this, 10);
        presetRow.setLayoutParams(prlp);

        String[] presetNames = {"60 FPS", "BALANCED", "ORIGINAL"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button pb = makeSegmentBtn(presetNames[i]);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) blp.leftMargin = WolverineTheme.dp(this, 6);
            pb.setLayoutParams(blp);
            pb.setOnClickListener(v -> {
                if (idx == 0) applyUe3Preset(new Ue3ConfigPatcher.GraphicsOptions(false, false, false, true, 256, 1));
                else if (idx == 1) applyUe3Preset(new Ue3ConfigPatcher.GraphicsOptions(false, false, false, true, 384, 2));
                else applyUe3Preset(new Ue3ConfigPatcher.GraphicsOptions(true, true, true, true, 512, 2));
            });
            presetBtns[i] = pb;
            presetRow.addView(pb);
        }
        mainCard.addView(presetRow);

        float initSens = parseFloat(props.getProperty("touch_camera_sensitivity", "2.20"), 2.20f);
        final TextView sensLbl = makeLabel(String.format("Camera Sensitivity: %.2fx", initSens), WolverineTheme.ADAMANTIUM);
        mainCard.addView(sensLbl);

        SeekBar sensBar = makeSeekBar(500, Math.max(50, Math.min(500, Math.round(initSens * 100f))),
                WolverineTheme.CRIMSON_BRIGHT);
        sensBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                float v = Math.max(0.50f, p / 100f);
                sensLbl.setText(String.format("Camera Sensitivity: %.2fx", v));
                props.setProperty("touch_camera_sensitivity", String.format("%.2f", v));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        mainCard.addView(sensBar);

        float initOpacity = parseFloat(props.getProperty("controls_opacity", "0.80"), 0.80f);
        opLblView = makeLabel(String.format("Controls Opacity: %d%%", Math.round(initOpacity * 100f)), WolverineTheme.ADAMANTIUM);
        opLblView.setPadding(0, WolverineTheme.dp(this, 8), 0, WolverineTheme.dp(this, 2));
        mainCard.addView(opLblView);

        opBarView = makeSeekBar(100, Math.max(30, Math.min(100, Math.round(initOpacity * 100f))),
                WolverineTheme.AMBER_CLAW);
        opBarView.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                int clamped = Math.max(30, p);
                opLblView.setText(String.format("Controls Opacity: %d%%", clamped));
                props.setProperty("controls_opacity", String.format("%.2f", clamped / 100f));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        mainCard.addView(opBarView);

        // === CONTROLLER & UNIVERSAL EXTERNAL GAMEPAD ===
        View ctrlDiv = new View(this);
        ctrlDiv.setBackgroundColor(WolverineTheme.STEEL_BORDER);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, WolverineTheme.dp(this, 1)));
        divLp.topMargin = WolverineTheme.dp(this, 10);
        divLp.bottomMargin = WolverineTheme.dp(this, 8);
        mainCard.addView(ctrlDiv, divLp);

        LinearLayout padHeader = new LinearLayout(this);
        padHeader.setOrientation(LinearLayout.HORIZONTAL);
        padHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView padHdrLbl = makeLabel("CONTROLLER & GAMEPAD", WolverineTheme.ADAMANTIUM);
        padHdrLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        padHeader.addView(padHdrLbl);

        gamepadStatusView = new TextView(this);
        gamepadStatusView.setTextSize(10.5f);
        gamepadStatusView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        gamepadStatusView.setTextColor(WolverineTheme.TEXT_MUTED);
        padHeader.addView(gamepadStatusView);
        mainCard.addView(padHeader);

        boolean initOnScreen = !"false".equalsIgnoreCase(props.getProperty("on_screen_controls", "true"));
        boolean initAutoHide = !"false".equalsIgnoreCase(props.getProperty("gamepad_auto_hide_touch", "true"));
        boolean initSwapAbxy = "true".equalsIgnoreCase(props.getProperty("gamepad_swap_abxy", "false"));

        cbOnScreenControls = makeCheckBox("On-Screen Touch Controls", initOnScreen);
        cbAutoHideTouch = makeCheckBox("Auto-Hide on Gamepad", initAutoHide);
        cbAutoHideTouch.setTextSize(12f);
        cbSwapAbxy = makeCheckBox("Swap A/B & X/Y (Nintendo)", initSwapAbxy);
        cbSwapAbxy.setTextSize(12f);

        cbOnScreenControls.setOnCheckedChangeListener((b, checked) -> {
            updateOnScreenDependentUi(checked);
            props.setProperty("on_screen_controls", checked ? "true" : "false");
            saveSettings();
        });
        cbAutoHideTouch.setOnCheckedChangeListener((b, checked) -> {
            props.setProperty("gamepad_auto_hide_touch", checked ? "true" : "false");
            saveSettings();
        });
        cbSwapAbxy.setOnCheckedChangeListener((b, checked) -> {
            props.setProperty("gamepad_swap_abxy", checked ? "true" : "false");
            saveSettings();
        });
        mainCard.addView(cbOnScreenControls);

        LinearLayout padFlagsRow = new LinearLayout(this);
        padFlagsRow.setOrientation(LinearLayout.HORIZONTAL);
        cbAutoHideTouch.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cbSwapAbxy.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        padFlagsRow.addView(cbAutoHideTouch);
        padFlagsRow.addView(cbSwapAbxy);
        mainCard.addView(padFlagsRow);

        updateOnScreenDependentUi(initOnScreen);

        gamepadProbe = new UniversalGamepadManager(this, new UniversalGamepadManager.Sink() {
            @Override public void onState(int buttons, float lt, float rt, float lx, float ly, float rx, float ry) {}
            @Override public void onGamepadActivity() {}
            @Override public void onDeviceListChanged(String summaryName, String eventToast) {
                runOnUiThread(() -> updateGamepadStatus(summaryName));
            }
        });

        // === COLLAPSIBLE ADVANCED SETTINGS ===
        advToggle = new TextView(this);
        advToggle.setText("Advanced Settings  ▾");
        advToggle.setTextSize(12.5f);
        advToggle.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        advToggle.setTextColor(WolverineTheme.ADAMANTIUM_DIM);
        advToggle.setGravity(Gravity.CENTER);
        advToggle.setPadding(WolverineTheme.dp(this, 12), WolverineTheme.dp(this, 10),
                WolverineTheme.dp(this, 12), WolverineTheme.dp(this, 10));
        advToggle.setBackground(WolverineTheme.makeCardDrawable(
                this, WolverineTheme.SURFACE_DARK, WolverineTheme.SURFACE_DARK,
                WolverineTheme.STEEL_BORDER, 10f));
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        atlp.topMargin = WolverineTheme.dp(this, 12);
        advToggle.setLayoutParams(atlp);
        advToggle.setOnClickListener(v -> toggleAdvanced());
        root.addView(advToggle);

        advPanel = makeCard();
        advPanel.setVisibility(View.GONE);
        root.addView(advPanel);

        cbDistortion = makeCheckBox("Heat Distortion (OFF = FPS Boost)", initUe3.distortion);
        cbMotionBlur = makeCheckBox("Motion Blur (OFF = Sharper & Faster)", initUe3.motionBlur);
        cbDof = makeCheckBox("Depth of Field (OFF = Fewer Resolves)", initUe3.depthOfField);
        cbBloom = makeCheckBox("Bloom Glow", initUe3.bloom);
        cbDistortion.setOnCheckedChangeListener((b, c) -> { if (!updatingUe3Ui) refreshUe3Ui(); });
        cbMotionBlur.setOnCheckedChangeListener((b, c) -> { if (!updatingUe3Ui) refreshUe3Ui(); });
        cbDof.setOnCheckedChangeListener((b, c) -> { if (!updatingUe3Ui) refreshUe3Ui(); });
        cbBloom.setOnCheckedChangeListener((b, c) -> { if (!updatingUe3Ui) refreshUe3Ui(); });
        advPanel.addView(cbDistortion);
        advPanel.addView(cbMotionBlur);
        advPanel.addView(cbDof);
        advPanel.addView(cbBloom);

        TextView shLbl = makeLabel("Dynamic Shadow Resolution", WolverineTheme.ADAMANTIUM);
        shLbl.setPadding(0, WolverineTheme.dp(this, 8), 0, WolverineTheme.dp(this, 4));
        advPanel.addView(shLbl);

        LinearLayout shadowRow = new LinearLayout(this);
        shadowRow.setOrientation(LinearLayout.HORIZONTAL);
        int[] shadowVals = {256, 384, 512};
        String[] shadowLabels = {"256 FAST", "384 MED", "512 ORIG"};
        for (int i = 0; i < 3; i++) {
            final int sv = shadowVals[i];
            Button sb = makeSegmentBtn(shadowLabels[i]);
            LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) sblp.leftMargin = WolverineTheme.dp(this, 6);
            sb.setLayoutParams(sblp);
            sb.setOnClickListener(v -> {
                selectedShadowRes = sv;
                refreshUe3Ui();
            });
            shadowBtns[i] = sb;
            shadowRow.addView(sb);
        }
        advPanel.addView(shadowRow);

        TextView detLbl = makeLabel("World Detail / Clutter Draws", WolverineTheme.ADAMANTIUM);
        detLbl.setPadding(0, WolverineTheme.dp(this, 8), 0, WolverineTheme.dp(this, 4));
        advPanel.addView(detLbl);

        LinearLayout detailRow = new LinearLayout(this);
        detailRow.setOrientation(LinearLayout.HORIZONTAL);
        int[] detVals = {1, 2};
        String[] detLabels = {"1 - BOOST", "2 - ORIGINAL"};
        for (int i = 0; i < 2; i++) {
            final int dv = detVals[i];
            Button db = makeSegmentBtn(detLabels[i]);
            LinearLayout.LayoutParams dblp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) dblp.leftMargin = WolverineTheme.dp(this, 6);
            db.setLayoutParams(dblp);
            db.setOnClickListener(v -> {
                selectedDetailMode = dv;
                refreshUe3Ui();
            });
            detailBtns[i] = db;
            detailRow.addView(db);
        }
        advPanel.addView(detailRow);

        ue3StatusView = new TextView(this);
        ue3StatusView.setTextSize(11f);
        ue3StatusView.setTextColor(WolverineTheme.EMERALD_READY);
        ue3StatusView.setPadding(0, WolverineTheme.dp(this, 6), 0, WolverineTheme.dp(this, 6));
        advPanel.addView(ue3StatusView);

        cbSwipeCam = makeCheckBox(
                "Swipe-to-Look Camera (Right Half)",
                !"virtual_stick".equalsIgnoreCase(props.getProperty("touch_camera_mode", "swipe_look")));
        cbInvertY = makeCheckBox(
                "Invert Camera Y-Axis",
                "true".equalsIgnoreCase(props.getProperty("touch_camera_invert_y", "false")));
        cbCache = makeCheckBox(
                "Pre-Compile All Shaders Before Game Starts",
                !"false".equalsIgnoreCase(props.getProperty("vulkan_shader_disk_cache", "true")));
        advPanel.addView(cbSwipeCam);
        advPanel.addView(cbInvertY);
        advPanel.addView(cbCache);

        cacheInfoView = new TextView(this);
        cacheInfoView.setTextSize(11.5f);
        cacheInfoView.setTextColor(WolverineTheme.TEXT_MUTED);
        cacheInfoView.setPadding(0, WolverineTheme.dp(this, 4), 0, WolverineTheme.dp(this, 8));
        advPanel.addView(cacheInfoView);

        Button recompileBtn = new Button(this);
        recompileBtn.setText("RECOMPILE ALL SHADERS NOW");
        recompileBtn.setTextColor(WolverineTheme.ADAMANTIUM);
        recompileBtn.setTextSize(12f);
        recompileBtn.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        recompileBtn.setBackground(WolverineTheme.makeSecondaryButtonDrawable(this, WolverineTheme.STEEL_BORDER));
        recompileBtn.setOnClickListener(v -> {
            File vkcache = new File(WolverineTheme.getShaderRoot(dataDir), "41560816.vkcache");
            if (vkcache.exists()) vkcache.delete();
            cbCache.setChecked(true);
            launchGame();
        });
        advPanel.addView(recompileBtn);

        setContentView(scroll);
        refreshUe3Ui();
        refreshStatusAndCache();
    }

    private void toggleAdvanced() {
        advExpanded = !advExpanded;
        advPanel.setVisibility(advExpanded ? View.VISIBLE : View.GONE);
        advToggle.setText(advExpanded ? "Advanced Settings  ▴" : "Advanced Settings  ▾");
    }

    private void onPlayClicked() {
        File xex = new File(dataDir, "default.xex");
        if (!xex.exists()) {
            new AlertDialog.Builder(this)
                    .setTitle("Game Files Needed")
                    .setMessage("default.xex was not found in app storage.\n\nUse Import Game Files to copy your Wolverine folder or .ZIP archive directly into the app.")
                    .setPositiveButton("IMPORT GAME FILES", (d, w) -> showImportOptionsDialog())
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        launchGame();
    }

    private void showImportOptionsDialog() {
        String[] options = {
                "Import Game Folder (Recommended)",
                "Import .ZIP Archive",
                "Import Individual File(s)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Import Wolverine Game Files")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        try {
                            startActivityForResult(intent, REQ_IMPORT_TREE);
                        } catch (Exception e) {
                            showInfo("Unavailable", "Folder picker could not be opened on this device.");
                        }
                    } else if (which == 1) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
                        try {
                            startActivityForResult(intent, REQ_IMPORT_ZIP);
                        } catch (Exception e) {
                            showInfo("Unavailable", "Archive picker could not be opened on this device.");
                        }
                    } else {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        try {
                            startActivityForResult(intent, REQ_IMPORT_FILES);
                        } catch (Exception e) {
                            showInfo("Unavailable", "File picker could not be opened on this device.");
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;

        if (requestCode == REQ_IMPORT_TREE) {
            Uri uri = data.getData();
            if (uri != null) runImportTask(REQ_IMPORT_TREE, uri, null);
        } else if (requestCode == REQ_IMPORT_ZIP) {
            Uri uri = data.getData();
            if (uri != null) runImportTask(REQ_IMPORT_ZIP, uri, null);
        } else if (requestCode == REQ_IMPORT_FILES) {
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (!uris.isEmpty()) runImportTask(REQ_IMPORT_FILES, null, uris);
        }
    }

    private void runImportTask(final int mode, final Uri singleUri, final List<Uri> multiUris) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(WolverineTheme.SURFACE_DARK);
        int p = WolverineTheme.dp(this, 18);
        box.setPadding(p, p, p, p);

        final TextView titleTv = new TextView(this);
        titleTv.setText("IMPORTING GAME FILES...");
        titleTv.setTextColor(WolverineTheme.TEXT_PRIMARY);
        titleTv.setTextSize(15f);
        titleTv.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        box.addView(titleTv);

        final TextView fileTv = new TextView(this);
        fileTv.setText("Preparing...");
        fileTv.setTextColor(WolverineTheme.ADAMANTIUM_DIM);
        fileTv.setTextSize(12f);
        fileTv.setPadding(0, WolverineTheme.dp(this, 8), 0, WolverineTheme.dp(this, 8));
        box.addView(fileTv);

        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setIndeterminate(true);
        bar.setProgressTintList(ColorStateList.valueOf(WolverineTheme.CRIMSON_BRIGHT));
        box.addView(bar);

        final TextView detailTv = new TextView(this);
        detailTv.setText("0 files");
        detailTv.setTextColor(WolverineTheme.AMBER_CLAW);
        detailTv.setTextSize(11.5f);
        detailTv.setPadding(0, WolverineTheme.dp(this, 6), 0, 0);
        box.addView(detailTv);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("CANCEL", (d, w) -> cancelled.set(true))
                .create();
        dlg.show();

        final long[] lastUiUpdateMs = {0L};
        final GameFileImporter.ProgressCallback cb = new GameFileImporter.ProgressCallback() {
            @Override
            public void onStatus(String message) {
                runOnUiThread(() -> fileTv.setText(message));
            }

            @Override
            public void onProgress(String currentFile, int filesDone, int totalFiles, long bytesDone, long totalBytes) {
                long now = System.currentTimeMillis();
                if (filesDone < totalFiles && (now - lastUiUpdateMs[0]) < 80L) return;
                lastUiUpdateMs[0] = now;
                runOnUiThread(() -> {
                    fileTv.setText(currentFile);
                    if (totalBytes > 0L) {
                        bar.setIndeterminate(false);
                        bar.setProgress((int) Math.min(1000L, (bytesDone * 1000L) / totalBytes));
                        detailTv.setText(String.format("%d / %d files  •  %s / %s",
                                filesDone, totalFiles,
                                GameFileImporter.formatBytes(bytesDone),
                                GameFileImporter.formatBytes(totalBytes)));
                    } else if (totalFiles > 0) {
                        bar.setIndeterminate(false);
                        bar.setProgress((int) Math.min(1000L, (filesDone * 1000L) / totalFiles));
                        detailTv.setText(String.format("%d / %d files  •  %s",
                                filesDone, totalFiles, GameFileImporter.formatBytes(bytesDone)));
                    }
                });
            }
        };

        new Thread(() -> {
            GameFileImporter.ImportResult res;
            if (mode == REQ_IMPORT_TREE) {
                res = GameFileImporter.importFromTreeUri(this, singleUri, dataDir, cb, cancelled);
            } else if (mode == REQ_IMPORT_ZIP) {
                res = GameFileImporter.importFromZipUri(this, singleUri, dataDir, cb, cancelled);
            } else {
                res = GameFileImporter.importSingleUris(this, multiUris, dataDir, cb, cancelled);
            }
            Ue3ConfigPatcher.apply(dataDir, currentUe3Options());
            final GameFileImporter.ImportResult finalRes = res;
            runOnUiThread(() -> {
                if (!isFinishing()) dlg.dismiss();
                refreshUe3Ui();
                refreshStatusAndCache();
                String titleStr = finalRes.ok ? (finalRes.hasDefaultXex ? "Import Complete" : "Files Copied (Need default.xex)")
                        : (finalRes.cancelled ? "Import Cancelled" : "Import Error");
                showInfo(titleStr, finalRes.message);
            });
        }, "x360-import").start();
    }

    private void showInfo(String title, String message) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gamepadProbe != null) {
            gamepadProbe.register();
            updateGamepadStatus(gamepadProbe.getPrimaryGamepadSummary());
        }
        refreshStatusAndCache();
    }

    @Override
    protected void onPause() {
        if (gamepadProbe != null) gamepadProbe.unregister();
        saveSettings();
        super.onPause();
    }

    private void updateOnScreenDependentUi(boolean enabled) {
        if (opBarView != null) {
            opBarView.setEnabled(enabled);
            opBarView.setAlpha(enabled ? 1.0f : 0.40f);
        }
        if (opLblView != null) {
            opLblView.setAlpha(enabled ? 1.0f : 0.45f);
        }
        if (cbAutoHideTouch != null) {
            cbAutoHideTouch.setEnabled(enabled);
            cbAutoHideTouch.setAlpha(enabled ? 1.0f : 0.45f);
        }
    }

    private void updateGamepadStatus(String summaryName) {
        if (gamepadStatusView == null) return;
        if (summaryName != null && !summaryName.isEmpty()) {
            String shortName = summaryName.length() > 26
                    ? summaryName.substring(0, 25) + "…"
                    : summaryName;
            gamepadStatusView.setText("● " + shortName);
            gamepadStatusView.setTextColor(WolverineTheme.EMERALD_READY);
        } else {
            gamepadStatusView.setText("USB / BT ready");
            gamepadStatusView.setTextColor(WolverineTheme.TEXT_MUTED);
        }
    }

    private void refreshStatusAndCache() {
        if (dataDir == null) return;
        File xex = new File(dataDir, "default.xex");
        if (xex.exists()) {
            statusBadge.setText("READY");
            statusBadge.setTextColor(WolverineTheme.EMERALD_READY);
            statusBadge.setBackground(WolverineTheme.makePillDrawable(
                    this, Color.parseColor("#052E16"), WolverineTheme.EMERALD_READY));
        } else {
            statusBadge.setText("NEEDS FILES");
            statusBadge.setTextColor(WolverineTheme.AMBER_CLAW);
            statusBadge.setBackground(WolverineTheme.makePillDrawable(
                    this, Color.parseColor("#451A03"), WolverineTheme.AMBER_CLAW));
        }

        if (cacheInfoView != null) {
            WolverineTheme.CacheStats stats = WolverineTheme.readShaderCacheStats(this, dataDir);
            String vkMb = stats.vkCacheBytes > 0
                    ? String.format("%.1f MB cache ready", stats.vkCacheBytes / (1024f * 1024f))
                    : "Will cache on launch";
            cacheInfoView.setText(String.format("Shaders: %d   •   Pipelines: %d   •   %s",
                    stats.shaderCount, stats.pipelineCount, vkMb));
        }
    }

    private void commitSettings() {
        props.setProperty("msaa", "false");
        props.setProperty("native_2x_msaa", "false");
        props.setProperty("resolution_scale", "1");
        props.setProperty("fps_cap", "60");
        props.setProperty("vsync", "true");
        props.setProperty("vulkan_shader_disk_cache", cbCache.isChecked() ? "true" : "false");
        props.setProperty("touch_camera_mode", cbSwipeCam.isChecked() ? "swipe_look" : "virtual_stick");
        props.setProperty("touch_camera_invert_y", cbInvertY.isChecked() ? "true" : "false");
        if (cbOnScreenControls != null) {
            props.setProperty("on_screen_controls", cbOnScreenControls.isChecked() ? "true" : "false");
        }
        if (cbAutoHideTouch != null) {
            props.setProperty("gamepad_auto_hide_touch", cbAutoHideTouch.isChecked() ? "true" : "false");
        }
        if (cbSwapAbxy != null) {
            props.setProperty("gamepad_swap_abxy", cbSwapAbxy.isChecked() ? "true" : "false");
        }
        Ue3ConfigPatcher.GraphicsOptions ue3 = currentUe3Options();
        Ue3ConfigPatcher.writeToProperties(props, ue3);
        saveSettings();
        Ue3ConfigPatcher.apply(dataDir, ue3);
    }

    private Ue3ConfigPatcher.GraphicsOptions currentUe3Options() {
        return new Ue3ConfigPatcher.GraphicsOptions(
                cbDistortion != null && cbDistortion.isChecked(),
                cbMotionBlur != null && cbMotionBlur.isChecked(),
                cbDof != null && cbDof.isChecked(),
                cbBloom == null || cbBloom.isChecked(),
                selectedShadowRes,
                selectedDetailMode);
    }

    private void applyUe3Preset(Ue3ConfigPatcher.GraphicsOptions opts) {
        updatingUe3Ui = true;
        try {
            cbDistortion.setChecked(opts.distortion);
            cbMotionBlur.setChecked(opts.motionBlur);
            cbDof.setChecked(opts.depthOfField);
            cbBloom.setChecked(opts.bloom);
            selectedShadowRes = opts.maxShadowResolution;
            selectedDetailMode = opts.detailMode;
        } finally {
            updatingUe3Ui = false;
        }
        refreshUe3Ui();
    }

    private void refreshUe3Ui() {
        Ue3ConfigPatcher.GraphicsOptions opts = currentUe3Options();
        int presetIdx = -1;
        if (!opts.distortion && !opts.motionBlur && !opts.depthOfField && opts.bloom
                && opts.maxShadowResolution == 256 && opts.detailMode == 1) presetIdx = 0;
        else if (!opts.distortion && !opts.motionBlur && !opts.depthOfField && opts.bloom
                && opts.maxShadowResolution == 384 && opts.detailMode == 2) presetIdx = 1;
        else if (opts.isOriginalDefault()) presetIdx = 2;

        for (int i = 0; i < 3; i++) styleSegmentBtn(presetBtns[i], i == presetIdx);
        int[] shadowVals = {256, 384, 512};
        for (int i = 0; i < 3; i++) styleSegmentBtn(shadowBtns[i], opts.maxShadowResolution == shadowVals[i]);
        styleSegmentBtn(detailBtns[0], opts.detailMode == 1);
        styleSegmentBtn(detailBtns[1], opts.detailMode == 2);

        if (ue3StatusView != null) {
            File cfg = new File(dataDir, "WGame/Localization/Xenon/Coalesced_int.bin");
            String tag = presetIdx == 0 ? "60 FPS BOOST" : (presetIdx == 1 ? "BALANCED" : (presetIdx == 2 ? "ORIGINAL" : "CUSTOM"));
            ue3StatusView.setText(String.format("Profile: %s  •  Native 720p  •  %s",
                    tag, cfg.exists() ? "Coalesced_int.bin ready" : "Waiting for game files"));
        }
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = WolverineTheme.dp(this, 14);
        card.setPadding(pad, WolverineTheme.dp(this, 12), pad, pad);
        card.setBackground(WolverineTheme.makeCardDrawable(
                this, WolverineTheme.SURFACE_CARD, WolverineTheme.SURFACE_DARK,
                WolverineTheme.STEEL_BORDER, 12f));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.topMargin = WolverineTheme.dp(this, 12);
        card.setLayoutParams(clp);
        return card;
    }

    private TextView makeLabel(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        tv.setTextColor(color);
        return tv;
    }

    private Button makeSegmentBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11f);
        b.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        b.setMinimumHeight(0);
        b.setMinHeight(0);
        b.setPadding(WolverineTheme.dp(this, 6), WolverineTheme.dp(this, 8),
                WolverineTheme.dp(this, 6), WolverineTheme.dp(this, 8));
        return b;
    }

    private void styleSegmentBtn(Button b, boolean active) {
        if (b == null) return;
        if (active) {
            b.setTextColor(Color.WHITE);
            b.setBackground(WolverineTheme.makeCardDrawable(
                    this, WolverineTheme.CRIMSON, WolverineTheme.CRIMSON_DARK,
                    WolverineTheme.AMBER_CLAW, 8f));
        } else {
            b.setTextColor(WolverineTheme.ADAMANTIUM_DIM);
            b.setBackground(WolverineTheme.makeCardDrawable(
                    this, WolverineTheme.SURFACE_ELEVATED, WolverineTheme.SURFACE_DARK,
                    WolverineTheme.STEEL_BORDER, 8f));
        }
    }

    private void launchGame() {
        commitSettings();
        startActivity(new Intent(this, GameActivity.class));
    }

    private CheckBox makeCheckBox(String label, boolean checked) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setTextColor(WolverineTheme.TEXT_PRIMARY);
        cb.setTextSize(13f);
        cb.setChecked(checked);
        cb.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{WolverineTheme.CRIMSON_BRIGHT, WolverineTheme.ADAMANTIUM_DIM}));
        cb.setPadding(WolverineTheme.dp(this, 6), WolverineTheme.dp(this, 3),
                0, WolverineTheme.dp(this, 3));
        return cb;
    }

    private SeekBar makeSeekBar(int max, int progress, int tintColor) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(progress);
        bar.setProgressTintList(ColorStateList.valueOf(tintColor));
        bar.setThumbTintList(ColorStateList.valueOf(WolverineTheme.ADAMANTIUM));
        return bar;
    }

    private void loadOrSeedSettings() {
        try {
            if (!settingsFile.exists()) {
                try (InputStream in = getAssets().open("settings.properties");
                     FileOutputStream out = new FileOutputStream(settingsFile)) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
            try (FileInputStream fis = new FileInputStream(settingsFile)) {
                props.load(fis);
            }
        } catch (Exception ignored) {}
    }

    private void saveSettings() {
        try (FileOutputStream fos = new FileOutputStream(settingsFile)) {
            props.store(fos, "X360AndroidStudio Runtime Settings");
        } catch (Exception ignored) {}
    }

    private static float parseFloat(String s, float fallback) {
        try { return Float.parseFloat(s); } catch (Exception e) { return fallback; }
    }
}
