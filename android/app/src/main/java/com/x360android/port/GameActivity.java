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
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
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
    private UniversalGamepadManager gamepadManager;
    private ShaderLoadingView shaderLoadingView;
    private TextView controlsPill;
    private ControlsEditorHelper editorHelper;
    private TextView fpsOverlay;
    private Handler mainHandler;
    private long phase5SinceMs = -1L;
    private boolean revealedGameUi = false;
    private long lastLayoutMtime = 0L;

    // On-screen controls & universal external gamepad state
    private boolean onScreenEnabled = true;
    private boolean autoHideOnGamepad = true;
    private boolean swapAbxy = false;
    private boolean autoHiddenByGamepad = false;
    private boolean consumingWakeGesture = false;

    // Merged input router state (touch overlay + all physical gamepads -> delta-only JNI)
    private final Object inputLock = new Object();
    private int touchButtons = 0;
    private float touchTrigL = 0f, touchTrigR = 0f;
    private float touchLx = 0f, touchLy = 0f, touchRx = 0f, touchRy = 0f;
    private int padButtons = 0;
    private float padTrigL = 0f, padTrigR = 0f;
    private float padLx = 0f, padLy = 0f, padRx = 0f, padRy = 0f;
    private int sentButtons = 0;
    private float sentTrigL = 0f, sentTrigR = 0f;
    private float sentLx = 0f, sentLy = 0f, sentRx = 0f, sentRy = 0f;

    private void syncMergedInputsLocked() {
        int nextButtons = touchButtons | padButtons;
        int changed = nextButtons ^ sentButtons;
        if (changed != 0) {
            for (int bit = 0; bit < 16; bit++) {
                int bm = 1 << bit;
                if ((changed & bm) != 0) {
                    nativeButton(bm, (nextButtons & bm) != 0);
                }
            }
            sentButtons = nextButtons;
        }
        float nextLt = Math.max(touchTrigL, padTrigL);
        if (Math.abs(nextLt - sentTrigL) > 0.004f || (nextLt == 0f && sentTrigL != 0f) || (nextLt == 1f && sentTrigL != 1f)) {
            sentTrigL = nextLt;
            nativeTrigger(0, nextLt);
        }
        float nextRt = Math.max(touchTrigR, padTrigR);
        if (Math.abs(nextRt - sentTrigR) > 0.004f || (nextRt == 0f && sentTrigR != 0f) || (nextRt == 1f && sentTrigR != 1f)) {
            sentTrigR = nextRt;
            nativeTrigger(1, nextRt);
        }
        boolean padLActive = (padLx != 0f || padLy != 0f);
        float nextLx = padLActive ? padLx : touchLx;
        float nextLy = padLActive ? padLy : touchLy;
        if (Math.abs(nextLx - sentLx) > 0.002f || Math.abs(nextLy - sentLy) > 0.002f
                || (nextLx == 0f && sentLx != 0f) || (nextLy == 0f && sentLy != 0f)) {
            sentLx = nextLx;
            sentLy = nextLy;
            nativeStick(0, nextLx, nextLy);
        }
        boolean padRActive = (padRx != 0f || padRy != 0f);
        float nextRx = padRActive ? padRx : touchRx;
        float nextRy = padRActive ? padRy : touchRy;
        if (Math.abs(nextRx - sentRx) > 0.002f || Math.abs(nextRy - sentRy) > 0.002f
                || (nextRx == 0f && sentRx != 0f) || (nextRy == 0f && sentRy != 0f)) {
            sentRx = nextRx;
            sentRy = nextRy;
            nativeStick(1, nextRx, nextRy);
        }
    }

    private void updateTouchVisibility() {
        boolean showTouch = revealedGameUi && onScreenEnabled && !autoHiddenByGamepad;
        boolean editing = overlay != null && overlay.isEditMode();
        if (overlay != null) {
            overlay.setVisibility((showTouch || editing) ? View.VISIBLE : View.GONE);
        }
        if (controlsPill != null) {
            controlsPill.setVisibility((showTouch && !editing) ? View.VISIBLE : View.GONE);
        }
    }

    private void loadControllerPrefs(Properties props) {
        onScreenEnabled = !"false".equalsIgnoreCase(props.getProperty("on_screen_controls", "true"));
        autoHideOnGamepad = !"false".equalsIgnoreCase(props.getProperty("gamepad_auto_hide_touch", "true"));
        swapAbxy = "true".equalsIgnoreCase(props.getProperty("gamepad_swap_abxy", "false"));
        if (!onScreenEnabled || !autoHideOnGamepad) {
            autoHiddenByGamepad = false;
        }
        if (gamepadManager != null) {
            gamepadManager.setSwapABXY(swapAbxy);
        }
    }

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

        loadControllerPrefs(props);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(WolverineTheme.BG_OBSIDIAN);

        SurfaceView sv = new SurfaceView(this);
        sv.getHolder().setFixedSize(960, 540);
        sv.getHolder().addCallback(this);
        frame.addView(sv);

        overlay = new TouchControllerView(this, new TouchControllerView.InputSink() {
            @Override public void onButton(int mask, boolean down) {
                synchronized (inputLock) {
                    if (down) touchButtons |= mask;
                    else touchButtons &= ~mask;
                    syncMergedInputsLocked();
                }
            }
            @Override public void onStick(int stick, float x, float y) {
                synchronized (inputLock) {
                    if (stick == 0) { touchLx = x; touchLy = y; }
                    else { touchRx = x; touchRy = y; }
                    syncMergedInputsLocked();
                }
            }
            @Override public void onTrigger(int trigger, float value) {
                synchronized (inputLock) {
                    if (trigger == 0) touchTrigL = value;
                    else touchTrigR = value;
                    syncMergedInputsLocked();
                }
            }
        });

        gamepadManager = new UniversalGamepadManager(this, new UniversalGamepadManager.Sink() {
            @Override
            public void onState(int buttons, float lt, float rt, float lx, float ly, float rx, float ry) {
                synchronized (inputLock) {
                    padButtons = buttons;
                    padTrigL = lt;
                    padTrigR = rt;
                    padLx = lx;
                    padLy = ly;
                    padRx = rx;
                    padRy = ry;
                    syncMergedInputsLocked();
                }
            }

            @Override
            public void onGamepadActivity() {
                if (revealedGameUi && onScreenEnabled && autoHideOnGamepad
                        && !autoHiddenByGamepad && (overlay == null || !overlay.isEditMode())) {
                    autoHiddenByGamepad = true;
                    if (overlay != null) overlay.releaseAllInputs();
                    updateTouchVisibility();
                }
            }

            @Override
            public void onDeviceListChanged(String summaryName, String eventToast) {
                if (eventToast != null && revealedGameUi && !isFinishing()) {
                    runOnUiThread(() -> Toast.makeText(GameActivity.this, eventToast, Toast.LENGTH_SHORT).show());
                }
            }
        });
        gamepadManager.setSwapABXY(swapAbxy);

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
        overlay.setVisibility(View.GONE);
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
            updateTouchVisibility();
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
        updateTouchVisibility();
        if (fpsOverlay != null) fpsOverlay.setVisibility(View.VISIBLE);
        if (shaderLoadingView != null && !shaderLoadingView.isFadingOut()) {
            shaderLoadingView.fadeOutAndHide(null);
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (revealedGameUi && onScreenEnabled && autoHiddenByGamepad
                && (overlay == null || !overlay.isEditMode())) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                autoHiddenByGamepad = false;
                consumingWakeGesture = true;
                updateTouchVisibility();
                return true;
            }
        }
        if (consumingWakeGesture) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                consumingWakeGesture = false;
            }
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (gamepadManager != null && gamepadManager.handleKeyEvent(event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (gamepadManager != null && gamepadManager.handleMotionEvent(event)) {
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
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
        if (gamepadManager != null) gamepadManager.register();
        if (dataDir != null) {
            Properties props = new Properties();
            try (FileInputStream fis = new FileInputStream(new File(dataDir, "settings.properties"))) {
                props.load(fis);
            } catch (Exception ignored) {}
            loadControllerPrefs(props);
            if (overlay != null && !overlay.isEditMode()) {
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
            updateTouchVisibility();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        consumingWakeGesture = false;
        if (overlay != null) overlay.releaseAllInputs();
        if (gamepadManager != null) {
            gamepadManager.resetAll();
            gamepadManager.unregister();
        }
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
