package com.x360android.port;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.util.Properties;

public class ControlsEditorActivity extends Activity {
    private ControlsEditorHelper editorHelper;
    private TouchControllerView controller;
    private File layoutFile;

    private static class TacticalBackdropView extends View {
        private final Paint bg = new Paint();
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);

        TacticalBackdropView(Context ctx) {
            super(ctx);
            grid.setColor(Color.argb(30, 203, 213, 225));
            grid.setStrokeWidth(1.5f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            bg.setShader(new RadialGradient(
                    w * 0.5f, h * 0.45f, Math.max(w, h) * 0.8f,
                    new int[]{Color.parseColor("#230B10"), Color.parseColor("#111622"), WolverineTheme.BG_OBSIDIAN},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, bg);

            float step = Math.max(48f, Math.min(w, h) * 0.1f);
            for (float x = 0; x < w; x += step) canvas.drawLine(x, 0, x, h, grid);
            for (float y = 0; y < h; y += step) canvas.drawLine(0, y, w, y, grid);

            WolverineTheme.drawClawSlashes(canvas, w * 0.5f, h * 0.52f, Math.min(w, h) * 0.42f, 45, 22f);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        File dataDir = getExternalFilesDir(null);
        if (dataDir == null) dataDir = getFilesDir();
        dataDir.mkdirs();

        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(new File(dataDir, "settings.properties"))) {
            props.load(fis);
        } catch (Exception ignored) {}
        float opacity = 0.80f;
        try { opacity = Float.parseFloat(props.getProperty("controls_opacity", "0.80")); } catch (Exception ignored) {}

        FrameLayout frame = new FrameLayout(this);
        frame.addView(new TacticalBackdropView(this));

        controller = new TouchControllerView(this, new TouchControllerView.InputSink() {
            @Override public void onButton(int mask, boolean down) {}
            @Override public void onStick(int stick, float x, float y) {}
            @Override public void onTrigger(int trigger, float value) {}
        });
        controller.setControlsOpacity(opacity);
        layoutFile = new File(dataDir, "controls_layout.json");
        controller.loadLayout(layoutFile);
        frame.addView(controller);

        TextView hint = new TextView(this);
        hint.setText("DRAG BUTTONS TO MOVE  •  TAP EDIT FOR CUSTOM ICONS & MAPPING, OR + ADD BTN");
        hint.setTextSize(10.5f);
        hint.setTextColor(WolverineTheme.ADAMANTIUM_DIM);
        hint.setPadding(16, 8, 16, 8);
        hint.setBackground(WolverineTheme.makePillDrawable(
                this, Color.argb(180, 12, 16, 24), WolverineTheme.STEEL_BORDER));
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = WolverineTheme.dp(this, 10);
        frame.addView(hint, hlp);

        editorHelper = new ControlsEditorHelper(this, controller, layoutFile, saved -> finish());
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tlp.topMargin = WolverineTheme.dp(this, 8);
        frame.addView(editorHelper.getToolbarView(), tlp);

        setContentView(frame);
        editorHelper.openEditor();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (controller != null && layoutFile != null) {
            controller.saveLayout(layoutFile);
        }
    }

    @Override
    public void onBackPressed() {
        if (editorHelper != null) {
            editorHelper.closeEditor(true);
        } else {
            super.onBackPressed();
        }
    }
}
