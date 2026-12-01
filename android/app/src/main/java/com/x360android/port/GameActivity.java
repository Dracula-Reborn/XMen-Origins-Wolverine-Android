package com.x360android.port;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.util.Properties;

public class GameActivity extends Activity implements SurfaceHolder.Callback {
    static {
        System.loadLibrary("x360_runtime");
    }

    private static native void nativeStart(String dataDir, Surface surface);
    private static native void nativeSurfaceChanged(Surface surface, int w, int h);
    private static native void nativeSurfaceDestroyed();
    private static native void nativeSetFocused(boolean focused);
    private static native boolean nativeIsRunning();
    private static native void nativeStop();
    private static native int nativeGetFps();
    private static native int[] nativeGetShaderCompileProgress();
    private static native long nativeGetPresentedFrames();
    private static native void nativeButton(int mask, boolean down);
    private static native void nativeStick(int stick, float x, float y);
    private static native void nativeTrigger(int trigger, float value);

    private boolean started = false;
    private File dataDir;
    private TouchControllerView overlay;
    private ShaderLoadingView shaderLoadingView;
    private TextView controlsPill;
    private ControlsEditorHelper editorHelper;
    private TextView fpsOverlay;
    private Handler mainHandler;
    private long phase5SinceMs = -1L;
    private boolean revealedGameUi = false;
    private long lastLayoutMtime = 0L;

    private final Runnable fpsUpdater = new Runnable() {
        @Override
        public void run() {
            if (fpsOverlay != null && revealedGameUi) {
                int fps = 0;
                try { fps = nativeGetFps(); } catch (Throwable ignored) {}
                fpsOverlay.setText(fps + " FPS");
            }
            if (mainHandler != null) mainHandler.postDelayed(this, 500);
        }
    };

    private final Runnable shaderProgressPoller = new Runnable() {
        @Override
        public void run() {
            if (revealedGameUi || shaderLoadingView == null) return;
            int phase = 0, done = 0, total = 0;
            long frames = 0L;
            try {
                int[] prog = nativeGetShaderCompileProgress();
                if (prog != null && prog.length >= 3) {
                    phase = prog[0];
                    done = prog[1];
                    total = prog[2];
                }
                frames = nativeGetPresentedFrames();
            } catch (Throwable ignored) {}

            shaderLoadingView.updateProgress(phase, done, total);
            if (phase >= 5 && phase5SinceMs < 0L) {
                phase5SinceMs = System.currentTimeMillis();
            }
            boolean ready = (phase >= 5 && frames > 0L)
                    || (phase >= 5 && phase5SinceMs > 0L && (System.currentTimeMillis() - phase5SinceMs) >= 650L)
                    || (frames > 2L);
            if (ready) {
                revealGameHud();
                return;
            }
            if (mainHandler != null) mainHandler.postDelayed(this, 50);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        ensureAppOwnedWGameDirs(getExternalFilesDir(null));
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        dataDir = getExternalFilesDir(null);
        if (dataDir == null) dataDir = getFilesDir();
        dataDir.mkdirs();
        WolverineTheme.seedShaderCacheIfNeeded(this, dataDir);

        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(new File(dataDir, "settings.properties"))) {
            props.load(fis);
        } catch (Exception ignored) {}
        Ue3ConfigPatcher.apply(dataDir, Ue3ConfigPatcher.fromProperties(props));

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(WolverineTheme.BG_OBSIDIAN);

        SurfaceView sv = new SurfaceView(this);
        sv.getHolder().setFixedSize(960, 540);
        sv.getHolder().addCallback(this);
        frame.addView(sv);

        overlay = new TouchControllerView(this, new TouchControllerView.InputSink() {
            @Override public void onButton(int mask, boolean down) { nativeButton(mask, down); }
            @Override public void onStick(int stick, float x, float y) { nativeStick(stick, x, y); }
            @Override public void onTrigger(int trigger, float value) { nativeTrigger(trigger, value); }
        });

        String camMode = props.getProperty("touch_camera_mode", "swipe_look");
        float camSens = 2.20f;
        try { camSens = Float.parseFloat(props.getProperty("touch_camera_sensitivity", "2.20")); } catch (Exception ignored) {}
        boolean camInvY = "true".equalsIgnoreCase(props.getProperty("touch_camera_invert_y", "false"));
        float ctrlOpacity = 0.80f;
        try { ctrlOpacity = Float.parseFloat(props.getProperty("controls_opacity", "0.80")); } catch (Exception ignored) {}
        overlay.configureCamera(camMode, camSens, camInvY);
        overlay.setControlsOpacity(ctrlOpacity);
        File layoutFile = new File(dataDir, "controls_layout.json");
        if (layoutFile.exists()) lastLayoutMtime = layoutFile.lastModified();
        overlay.loadLayout(layoutFile);
        overlay.setVisibility(View.INVISIBLE);
        frame.addView(overlay);

        // Top-left Weapon-X Controls customize pill
        controlsPill = new TextView(this);
        controlsPill.setText("CONTROLS");
        controlsPill.setTextSize(10.5f);
        controlsPill.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        controlsPill.setTextColor(WolverineTheme.ADAMANTIUM);
        controlsPill.setPadding(WolverineTheme.dp(this, 10), WolverineTheme.dp(this, 5),
                WolverineTheme.dp(this, 10), WolverineTheme.dp(this, 5));
        controlsPill.setBackground(WolverineTheme.makePillDrawable(
                this, Color.argb(175, 16, 20, 30), WolverineTheme.CRIMSON));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        clp.leftMargin = WolverineTheme.dp(this, 175);
        clp.topMargin = WolverineTheme.dp(this, 8);
        controlsPill.setVisibility(View.INVISIBLE);
        controlsPill.setOnClickListener(v -> {
            if (editorHelper != null) {
                controlsPill.setVisibility(View.GONE);
                if (fpsOverlay != null) fpsOverlay.setVisibility(View.GONE);
                editorHelper.openEditor();
            }
        });
        frame.addView(controlsPill, clp);

        editorHelper = new ControlsEditorHelper(this, overlay, layoutFile, saved -> {
            if (controlsPill != null && revealedGameUi) {
                controlsPill.setVisibility(View.VISIBLE);
            }
            if (fpsOverlay != null && revealedGameUi) {
                fpsOverlay.setVisibility(View.VISIBLE);
            }
        });
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tlp.topMargin = WolverineTheme.dp(this, 8);
        frame.addView(editorHelper.getToolbarView(), tlp);

        // Top-center FPS HUD overlay
        fpsOverlay = new TextView(this);
        fpsOverlay.setText("60 FPS");
        fpsOverlay.setTextColor(WolverineTheme.AMBER_CLAW);
        fpsOverlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        fpsOverlay.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        fpsOverlay.setShadowLayer(3f, 0f, 1.5f, 0xE6000000);
        fpsOverlay.setClickable(false);
        fpsOverlay.setFocusable(false);
        fpsOverlay.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        flp.topMargin = WolverineTheme.dp(this, 8);
        frame.addView(fpsOverlay, flp);

        // Fullscreen Wolverine Pre-Game Shader Compiler View
        shaderLoadingView = new ShaderLoadingView(this);
        frame.addView(shaderLoadingView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(frame);
        mainHandler = new Handler(Looper.getMainLooper());
        boolean alreadyRunning = false;
        try { alreadyRunning = nativeIsRunning(); } catch (Throwable ignored) {}
        if (alreadyRunning) {
            started = true;
            try {
                if (nativeGetPresentedFrames() > 0L) {
                    revealGameHud();
                }
            } catch (Throwable ignored) {}
        }
        if (!revealedGameUi) {
            mainHandler.postDelayed(shaderProgressPoller, 50);
        }
        mainHandler.postDelayed(fpsUpdater, 500);
    }

    private void revealGameHud() {
        if (revealedGameUi) return;
        revealedGameUi = true;
        if (overlay != null) overlay.setVisibility(View.VISIBLE);
        if (controlsPill != null) controlsPill.setVisibility(View.VISIBLE);
        if (fpsOverlay != null) fpsOverlay.setVisibility(View.VISIBLE);
        if (shaderLoadingView != null && !shaderLoadingView.isFadingOut()) {
            shaderLoadingView.fadeOutAndHide(null);
        }
    }

    @SuppressLint("NewApi")
    private void applySurface60HzCadence(Surface surface) {
        if (surface == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                        Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS);
            } else if (Build.VERSION.SDK_INT >= 30) {
                surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        Surface s = holder.getSurface();
        applySurface60HzCadence(s);
        boolean runtimeAlive = false;
        try { runtimeAlive = nativeIsRunning(); } catch (Throwable ignored) {}
        if (!started && !runtimeAlive) {
            started = true;
            String dir = dataDir.getAbsolutePath();
            new Thread(() -> nativeStart(dir, s), "x360-main").start();
        } else {
            started = true;
            Rect r = holder.getSurfaceFrame();
            int w = (r != null && r.width() > 0) ? r.width() : 960;
            int h = (r != null && r.height() > 0) ? r.height() : 540;
            nativeSurfaceChanged(s, w, h);
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        Surface s = holder.getSurface();
        applySurface60HzCadence(s);
        nativeSurfaceChanged(s, width, height);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (overlay != null) overlay.releaseAllInputs();
        nativeSurfaceDestroyed();
    }

    @Override
    public void onBackPressed() {
        if (overlay != null && overlay.isEditMode() && editorHelper != null) {
            editorHelper.closeEditor(true);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Exit Game?")
                .setMessage("Return to the Wolverine Launcher? Current progress will stop.")
                .setNegativeButton("Keep Playing", null)
                .setPositiveButton("Exit", (d, w) -> finish())
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        try { nativeSetFocused(true); } catch (Throwable ignored) {}
        if (overlay != null && !overlay.isEditMode() && dataDir != null) {
            Properties props = new Properties();
            try (FileInputStream fis = new FileInputStream(new File(dataDir, "settings.properties"))) {
                props.load(fis);
            } catch (Exception ignored) {}
            String camMode = props.getProperty("touch_camera_mode", "swipe_look");
            float camSens = 2.20f;
            try { camSens = Float.parseFloat(props.getProperty("touch_camera_sensitivity", "2.20")); } catch (Exception ignored) {}
            boolean camInvY = "true".equalsIgnoreCase(props.getProperty("touch_camera_invert_y", "false"));
            float ctrlOpacity = 0.80f;
            try { ctrlOpacity = Float.parseFloat(props.getProperty("controls_opacity", "0.80")); } catch (Exception ignored) {}
            overlay.configureCamera(camMode, camSens, camInvY);
            overlay.setControlsOpacity(ctrlOpacity);
            File layoutFile = new File(dataDir, "controls_layout.json");
            if (layoutFile.exists() && layoutFile.lastModified() != lastLayoutMtime) {
                lastLayoutMtime = layoutFile.lastModified();
                overlay.loadLayout(layoutFile);
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (overlay != null) overlay.releaseAllInputs();
        try { nativeSetFocused(false); } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        if (mainHandler != null) mainHandler.removeCallbacksAndMessages(null);
        if (isFinishing()) {
            nativeStop();
        } else {
            try { nativeSurfaceDestroyed(); } catch (Throwable ignored) {}
        }
        super.onDestroy();
    }

    private void ensureAppOwnedWGameDirs(File filesDir) {
        if (filesDir == null) return;
        String[] rels = {
                "WGame",
                "WGame/CookedXenon",
                "WGame/Localization",
                "WGame/Localization/Xenon",
                "WGame/Movies"
        };
        for (String rel : rels) {
            File d = new File(filesDir, rel);
            if (!d.exists()) d.mkdirs();
        }
    }
}
