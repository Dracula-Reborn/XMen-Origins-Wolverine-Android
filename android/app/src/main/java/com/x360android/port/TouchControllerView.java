package com.x360android.port;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class TouchControllerView extends View {
    public interface InputSink {
        void onButton(int mask, boolean down);
        void onStick(int stick, float x, float y);
        void onTrigger(int trigger, float value);
    }

    public interface EditListener {
        void onSelectionChanged(Control selected);
        void onLayoutModified();
    }

    public static final int UP = 0x1, DOWN = 0x2, LEFT = 0x4, RIGHT = 0x8, START = 0x10, BACK = 0x20,
            L3 = 0x40, R3 = 0x80, LB = 0x100, RB = 0x200, A = 0x1000, B = 0x2000, X = 0x4000, Y = 0x8000;

    public static final int KIND_BTN = 0, KIND_STICK = 1;

    private static final long MIN_TAP_HOLD_MS = 85L;
    private static final long COMBO_LEAD_MS = 35L;
    private static final long MIN_COMBO_HOLD_MS = 135L;

    public static class Control {
        public String id;
        public boolean builtIn;
        public boolean visible = true;
        public int kind;
        public int mask;
        public int index;
        public boolean trigL;
        public boolean trigR;
        public String label;
        public boolean isPill;
        public float nx;
        public float ny;
        public float scale = 1.0f;
        public int accentColor;
        public String icon = WolverineIcons.ICON_AUTO;

        float cx, cy, r;
        final RectF rect = new RectF();
        boolean pressed;
        float vx, vy;

        int liveMask = 0;
        boolean liveTrigL = false;
        boolean liveTrigR = false;
        long pressStartMs = 0L;
        Runnable comboStageRunnable;
        Runnable releaseHoldRunnable;
        Runnable comboTailRunnable;

        Control(String id, boolean builtIn, int kind, int mask, int index,
                boolean trigL, boolean trigR, String label, boolean isPill,
                float nx, float ny, float scale, int accentColor, String icon) {
            this.id = id;
            this.builtIn = builtIn;
            this.kind = kind;
            this.mask = mask;
            this.index = index;
            this.trigL = trigL;
            this.trigR = trigR;
            this.label = label;
            this.isPill = isPill;
            this.nx = nx;
            this.ny = ny;
            this.scale = scale;
            this.accentColor = accentColor;
            this.icon = (icon == null || icon.isEmpty()) ? WolverineIcons.ICON_AUTO : icon;
        }

        boolean hit(float x, float y, float slop) {
            if (!rect.isEmpty()) {
                return x >= rect.left - slop && x <= rect.right + slop
                        && y >= rect.top - slop && y <= rect.bottom + slop;
            }
            float dx = x - cx, dy = y - cy;
            return dx * dx + dy * dy <= (r + slop) * (r + slop);
        }
    }

    private final InputSink sink;
    private final List<Control> controls = new ArrayList<>();
    private final SparseArray<Control> activeTouches = new SparseArray<>();
    private int lastSentButtons = 0;
    private boolean lastSentTrigL = false;
    private boolean lastSentTrigR = false;

    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint slashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tempRect = new RectF();
    private final Path dpadPath = new Path();

    private boolean swipeCameraEnabled = true;
    private float cameraSensitivity = 2.20f;
    private boolean cameraInvertY = false;
    private float controlsOpacity = 0.80f;

    private int cameraPointerId = -1;
    private float camLastX = 0f, camLastY = 0f;
    private long camLastTimeMs = 0L;
    private float camPendingDx = 0f, camPendingDy = 0f;
    private float camSmoothVxDp = 0f, camSmoothVyDp = 0f;
    private final Runnable camReset = this::resetCameraStick;

    private boolean editMode = false;
    private EditListener editListener;
    private Control selectedControl = null;
    private int dragPointerId = -1;
    private float dragOffsetX = 0f, dragOffsetY = 0f;
    private int extraCounter = 1;

    private void resetCameraStick() {
        camSmoothVxDp = 0f;
        camSmoothVyDp = 0f;
        camPendingDx = 0f;
        camPendingDy = 0f;
        if (cameraPointerId != -1 && sink != null) sink.onStick(1, 0f, 0f);
    }

    public TouchControllerView(Context ctx, InputSink sink) {
        super(ctx);
        this.sink = sink;
        shadowPaint.setStyle(Paint.Style.FILL);
        fillPaint.setStyle(Paint.Style.FILL);
        rimPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStyle(Paint.Style.STROKE);
        slashPaint.setStyle(Paint.Style.FILL);

        textPaint.setColor(WolverineTheme.TEXT_PRIMARY);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));

        selectPaint.setStyle(Paint.Style.STROKE);
        selectPaint.setStrokeWidth(4.5f);
        selectPaint.setColor(WolverineTheme.AMBER_CLAW);
        selectPaint.setPathEffect(new DashPathEffect(new float[]{14f, 8f}, 0f));

        initDefaultControls();
    }

    public void configureCamera(String mode, float sensitivity, boolean invertY) {
        this.swipeCameraEnabled = !"virtual_stick".equalsIgnoreCase(mode);
        this.cameraSensitivity = Math.max(0.25f, Math.min(6.0f, sensitivity));
        this.cameraInvertY = invertY;
    }

    public void setControlsOpacity(float opacity) {
        this.controlsOpacity = clamp(opacity, 0.30f, 1.0f);
        invalidate();
    }

    public void setEditListener(EditListener listener) {
        this.editListener = listener;
    }

    public boolean isEditMode() {
        return editMode;
    }

    public Control getSelectedControl() {
        return selectedControl;
    }

    public void setEditMode(boolean enabled) {
        if (this.editMode == enabled) return;
        releaseAllInputs();
        this.editMode = enabled;
        this.dragPointerId = -1;
        if (!enabled) {
            selectedControl = null;
        } else if (selectedControl == null && !controls.isEmpty()) {
            selectedControl = controls.size() > 2 ? controls.get(2) : controls.get(0);
        }
        if (editListener != null) editListener.onSelectionChanged(selectedControl);
        invalidate();
    }

    private void cancelControlCallbacks(Control c) {
        if (c.comboStageRunnable != null) {
            removeCallbacks(c.comboStageRunnable);
            c.comboStageRunnable = null;
        }
        if (c.releaseHoldRunnable != null) {
            removeCallbacks(c.releaseHoldRunnable);
            c.releaseHoldRunnable = null;
        }
        if (c.comboTailRunnable != null) {
            removeCallbacks(c.comboTailRunnable);
            c.comboTailRunnable = null;
        }
    }

    public void releaseAllInputs() {
        activeTouches.clear();
        cameraPointerId = -1;
        camSmoothVxDp = 0f;
        camSmoothVyDp = 0f;
        camPendingDx = 0f;
        camPendingDy = 0f;
        removeCallbacks(camReset);
        for (Control c : controls) {
            cancelControlCallbacks(c);
            c.pressed = false;
            c.liveMask = 0;
            c.liveTrigL = false;
            c.liveTrigR = false;
            c.vx = 0f;
            c.vy = 0f;
        }
        syncNativeButtons();
        if (sink != null) {
            sink.onStick(0, 0f, 0f);
            sink.onStick(1, 0f, 0f);
        }
        invalidate();
    }

    private void initDefaultControls() {
        for (Control c : controls) cancelControlCallbacks(c);
        controls.clear();
        extraCounter = 1;
        controls.add(new Control("stick_l", true, KIND_STICK, 0, 0, false, false, "L", false, 0.14f, 0.62f, 1.0f, WolverineTheme.CRIMSON, WolverineIcons.ICON_AUTO));
        controls.add(new Control("stick_r", true, KIND_STICK, 0, 1, false, false, "R", false, 0.71f, 0.78f, 1.0f, WolverineTheme.CRIMSON, WolverineIcons.ICON_AUTO));

        // Face buttons (Wolverine tactical palette + custom icons)
        controls.add(new Control("btn_a", true, KIND_BTN, A, 0, false, false, "A", false, 0.86f, 0.75f, 1.0f, Color.parseColor("#EAB308"), WolverineIcons.ICON_JUMP));
        controls.add(new Control("btn_b", true, KIND_BTN, B, 0, false, false, "B", false, 0.93f, 0.56f, 1.0f, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_GRAB));
        controls.add(new Control("btn_x", true, KIND_BTN, X, 0, false, false, "X", false, 0.79f, 0.56f, 1.0f, Color.parseColor("#38BDF8"), WolverineIcons.ICON_CLAW_SLASH));
        controls.add(new Control("btn_y", true, KIND_BTN, Y, 0, false, false, "Y", false, 0.86f, 0.37f, 1.0f, WolverineTheme.AMBER_CLAW, WolverineIcons.ICON_CLAW_CROSS));

        // Shoulders & Triggers
        controls.add(new Control("btn_lb", true, KIND_BTN, LB, 0, false, false, "LB", true, 0.095f, 0.21f, 1.0f, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_RAGE));
        controls.add(new Control("btn_rb", true, KIND_BTN, RB, 0, false, false, "RB", true, 0.905f, 0.21f, 1.0f, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_LUNGE));
        controls.add(new Control("trig_lt", true, KIND_BTN, 0, 0, true, false, "LT", true, 0.095f, 0.09f, 1.0f, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_TARGET));
        controls.add(new Control("trig_rt", true, KIND_BTN, 0, 1, false, true, "RT", true, 0.905f, 0.09f, 1.0f, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_SHIELD));

        // Back / Start
        controls.add(new Control("btn_back", true, KIND_BTN, BACK, 0, false, false, "BACK", true, 0.435f, 0.085f, 0.92f, WolverineTheme.ADAMANTIUM_DIM, WolverineIcons.ICON_MENU));
        controls.add(new Control("btn_start", true, KIND_BTN, START, 0, false, false, "START", true, 0.565f, 0.085f, 0.92f, WolverineTheme.ADAMANTIUM_DIM, WolverineIcons.ICON_PAUSE));

        // D-Pad
        controls.add(new Control("dpad_up", true, KIND_BTN, UP, 0, false, false, "^", false, 0.28f, 0.67f, 1.0f, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_NONE));
        controls.add(new Control("dpad_down", true, KIND_BTN, DOWN, 0, false, false, "v", false, 0.28f, 0.89f, 1.0f, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_NONE));
        controls.add(new Control("dpad_left", true, KIND_BTN, LEFT, 0, false, false, "<", false, 0.22f, 0.78f, 1.0f, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_NONE));
        controls.add(new Control("dpad_right", true, KIND_BTN, RIGHT, 0, false, false, ">", false, 0.34f, 0.78f, 1.0f, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_NONE));
    }

    public Control addExtraButton(String label, int mask, boolean trigL, boolean trigR, boolean isPill, int accentColor) {
        return addExtraButton(label, mask, trigL, trigR, isPill, accentColor, WolverineIcons.ICON_AUTO);
    }

    public Control addExtraButton(String label, int mask, boolean trigL, boolean trigR, boolean isPill, int accentColor, String icon) {
        String id = "extra_" + (extraCounter++);
        // Stagger spawn positions near mid-screen so newly added buttons don't stack directly on top of each other
        float[][] slots = {
                {0.50f, 0.74f}, {0.42f, 0.55f}, {0.58f, 0.55f},
                {0.50f, 0.40f}, {0.38f, 0.30f}, {0.62f, 0.30f}
        };
        int extraCount = 0;
        for (Control existing : controls) {
            if (!existing.builtIn) extraCount++;
        }
        int idx = extraCount % slots.length;
        String resolvedIcon = (icon == null || icon.isEmpty()) ? WolverineIcons.ICON_AUTO : icon;
        Control c = new Control(id, false, KIND_BTN, mask, 0, trigL, trigR,
                (label == null || label.trim().isEmpty()) ? "BTN" : label.trim(),
                isPill, slots[idx][0], slots[idx][1], 1.0f,
                accentColor == 0 ? WolverineTheme.AMBER_CLAW : accentColor,
                resolvedIcon);
        controls.add(c);
        selectedControl = c;
        layoutControls(getWidth(), getHeight());
        if (editListener != null) {
            editListener.onSelectionChanged(selectedControl);
            editListener.onLayoutModified();
        }
        invalidate();
        return c;
    }

    public void updateControlMapping(Control c, String label, int mask, boolean trigL, boolean trigR,
                                     boolean isPill, int accentColor, String icon) {
        if (c == null) return;
        cancelControlCallbacks(c);
        c.pressed = false;
        c.liveMask = 0;
        c.liveTrigL = false;
        c.liveTrigR = false;
        if (label != null && !label.trim().isEmpty()) {
            c.label = label.trim();
        }
        if (c.kind == KIND_BTN && !c.id.startsWith("dpad_")) {
            c.mask = mask;
            c.trigL = trigL;
            c.trigR = trigR;
            c.isPill = isPill;
        }
        if (accentColor != 0) {
            c.accentColor = accentColor;
        }
        c.icon = (icon == null || icon.isEmpty()) ? WolverineIcons.ICON_AUTO : icon;
        syncNativeButtons();
        layoutControls(getWidth(), getHeight());
        if (editListener != null) {
            editListener.onSelectionChanged(selectedControl);
            editListener.onLayoutModified();
        }
        invalidate();
    }

    public boolean removeSelectedExtraButton() {
        if (selectedControl == null || selectedControl.builtIn) return false;
        cancelControlCallbacks(selectedControl);
        controls.remove(selectedControl);
        selectedControl = controls.isEmpty() ? null : controls.get(controls.size() - 1);
        syncNativeButtons();
        if (editListener != null) {
            editListener.onSelectionChanged(selectedControl);
            editListener.onLayoutModified();
        }
        invalidate();
        return true;
    }

    public boolean toggleSelectedVisibility() {
        if (selectedControl == null) return false;
        selectedControl.visible = !selectedControl.visible;
        if (!selectedControl.visible) {
            cancelControlCallbacks(selectedControl);
            selectedControl.pressed = false;
            selectedControl.liveMask = 0;
            selectedControl.liveTrigL = false;
            selectedControl.liveTrigR = false;
            syncNativeButtons();
        }
        if (editListener != null) {
            editListener.onSelectionChanged(selectedControl);
            editListener.onLayoutModified();
        }
        invalidate();
        return true;
    }

    public void adjustSelectedScale(float delta) {
        if (selectedControl == null) return;
        selectedControl.scale = clamp(selectedControl.scale + delta, 0.60f, 1.80f);
        layoutControls(getWidth(), getHeight());
        if (editListener != null) {
            editListener.onSelectionChanged(selectedControl);
            editListener.onLayoutModified();
        }
        invalidate();
    }

    public void resetToDefaults() {
        releaseAllInputs();
        initDefaultControls();
        selectedControl = editMode ? (controls.size() > 2 ? controls.get(2) : null) : null;
        layoutControls(getWidth(), getHeight());
        if (editListener != null) {
            editListener.onSelectionChanged(selectedControl);
            editListener.onLayoutModified();
        }
        invalidate();
    }

    public void saveLayout(File file) {
        if (file == null) return;
        try {
            JSONObject root = new JSONObject();
            root.put("version", 3);
            JSONArray arr = new JSONArray();
            for (Control c : controls) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("builtIn", c.builtIn);
                o.put("visible", c.visible);
                o.put("kind", c.kind);
                o.put("mask", c.mask);
                o.put("index", c.index);
                o.put("trigL", c.trigL);
                o.put("trigR", c.trigR);
                o.put("label", c.label);
                o.put("isPill", c.isPill);
                o.put("nx", c.nx);
                o.put("ny", c.ny);
                o.put("scale", c.scale);
                o.put("accentColor", c.accentColor);
                o.put("icon", c.icon == null ? WolverineIcons.ICON_AUTO : c.icon);
                arr.put(o);
            }
            root.put("controls", arr);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
    }

    public void loadLayout(File file) {
        if (file == null || !file.exists()) return;
        try (FileInputStream fis = new FileInputStream(file);
             BufferedReader br = new BufferedReader(new InputStreamReader(fis, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            JSONObject root = new JSONObject(sb.toString());
            JSONArray arr = root.optJSONArray("controls");
            if (arr == null || arr.length() == 0) return;

            initDefaultControls();
            int maxExtraIdx = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                boolean builtIn = o.optBoolean("builtIn", false);
                Control target = findControlById(id);
                if (target != null) {
                    target.visible = o.optBoolean("visible", true);
                    target.nx = clamp((float) o.optDouble("nx", target.nx), 0.04f, 0.96f);
                    target.ny = clamp((float) o.optDouble("ny", target.ny), 0.05f, 0.95f);
                    target.scale = clamp((float) o.optDouble("scale", target.scale), 0.60f, 1.80f);
                    if (o.has("label")) target.label = o.optString("label", target.label);
                    if (target.kind == KIND_BTN && !target.id.startsWith("dpad_")) {
                        if (o.has("mask")) target.mask = o.optInt("mask", target.mask);
                        if (o.has("trigL")) target.trigL = o.optBoolean("trigL", target.trigL);
                        if (o.has("trigR")) target.trigR = o.optBoolean("trigR", target.trigR);
                        if (o.has("isPill")) target.isPill = o.optBoolean("isPill", target.isPill);
                    }
                    if (o.has("accentColor")) target.accentColor = o.optInt("accentColor", target.accentColor);
                    if (o.has("icon")) target.icon = o.optString("icon", target.icon);
                } else if (!builtIn && !id.isEmpty()) {
                    if (id.startsWith("extra_")) {
                        try {
                            maxExtraIdx = Math.max(maxExtraIdx, Integer.parseInt(id.substring(6)));
                        } catch (NumberFormatException ignored) {}
                    }
                    Control extra = new Control(
                            id, false,
                            o.optInt("kind", KIND_BTN),
                            o.optInt("mask", 0),
                            o.optInt("index", 0),
                            o.optBoolean("trigL", false),
                            o.optBoolean("trigR", false),
                            o.optString("label", "BTN"),
                            o.optBoolean("isPill", false),
                            clamp((float) o.optDouble("nx", 0.5f), 0.04f, 0.96f),
                            clamp((float) o.optDouble("ny", 0.5f), 0.05f, 0.95f),
                            clamp((float) o.optDouble("scale", 1.0f), 0.60f, 1.80f),
                            o.optInt("accentColor", WolverineTheme.AMBER_CLAW),
                            o.optString("icon", WolverineIcons.ICON_AUTO));
                    extra.visible = o.optBoolean("visible", true);
                    controls.add(extra);
                }
            }
            extraCounter = Math.max(1, maxExtraIdx + 1);
            layoutControls(getWidth(), getHeight());
            invalidate();
        } catch (Exception ignored) {}
    }

    private Control findControlById(String id) {
        for (Control c : controls) {
            if (c.id.equals(id)) return c;
        }
        return null;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        layoutControls(w, h);
    }

    private void layoutControls(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float u = Math.min(w, h);
        float stickR = u * 0.125f;
        float btnR = u * 0.064f;
        float dpadR = btnR * 0.72f;

        for (Control c : controls) {
            float cx = c.nx * w;
            float cy = c.ny * h;
            if (c.kind == KIND_STICK) {
                float baseR = (c.index == 1) ? stickR * 0.76f : stickR;
                setCircle(c, cx, cy, baseR * c.scale);
            } else if (c.isPill) {
                float hw = w * 0.062f * c.scale;
                float hh = h * 0.050f * c.scale;
                if (c.label != null && c.label.length() > 4) hw *= 1.18f;
                setRect(c, cx - hw, cy - hh, cx + hw, cy + hh);
            } else if (c.id.startsWith("dpad_")) {
                setCircle(c, cx, cy, dpadR * c.scale);
            } else {
                setCircle(c, cx, cy, btnR * c.scale);
            }
        }
    }

    private void setCircle(Control c, float cx, float cy, float r) {
        c.cx = cx; c.cy = cy; c.r = r; c.rect.setEmpty();
    }

    private void setRect(Control c, float l, float t, float r, float b) {
        c.rect.set(l, t, r, b);
        c.cx = (l + r) * 0.5f;
        c.cy = (t + b) * 0.5f;
        c.r = Math.min(r - l, b - t) * 0.5f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float u = Math.min(w, h);

        float alphaMul = editMode ? 0.96f : controlsOpacity;

        for (Control c : controls) {
            if (!c.visible && !editMode) continue;
            float itemAlpha = c.visible ? alphaMul : alphaMul * 0.30f;
            int a255 = Math.round(itemAlpha * 255f);

            shadowPaint.setColor(Color.argb(Math.round(95 * itemAlpha), 0, 0, 0));

            if (c.pressed) {
                glowPaint.setShader(new RadialGradient(
                        c.cx, c.cy, c.r * 1.55f,
                        new int[]{Color.argb(Math.round(145 * itemAlpha), 239, 68, 68), Color.TRANSPARENT},
                        new float[]{0.35f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(c.cx, c.cy, c.r * 1.55f, glowPaint);
            }

            if (!c.rect.isEmpty()) {
                tempRect.set(c.rect.left, c.rect.top + 3f, c.rect.right, c.rect.bottom + 3f);
                canvas.drawRoundRect(tempRect, 18f, 18f, shadowPaint);

                fillPaint.setColor(c.pressed
                        ? Color.argb(Math.min(240, Math.round(210 * itemAlpha)), 205, 32, 38)
                        : Color.argb(Math.round(174 * itemAlpha), 14, 18, 28));
                canvas.drawRoundRect(c.rect, 18f, 18f, fillPaint);

                rimPaint.setStrokeWidth(2.6f);
                rimPaint.setColor(c.pressed
                        ? WolverineTheme.AMBER_CLAW
                        : withAlpha(WolverineTheme.ADAMANTIUM, Math.round(170 * itemAlpha)));
                canvas.drawRoundRect(c.rect, 18f, 18f, rimPaint);

                tempRect.set(c.rect.left + 3f, c.rect.top + 3f, c.rect.right - 3f, c.rect.bottom - 3f);
                accentPaint.setStrokeWidth(1.6f);
                accentPaint.setColor(withAlpha(c.pressed ? WolverineTheme.AMBER_CLAW : c.accentColor,
                        Math.round(145 * itemAlpha)));
                canvas.drawRoundRect(tempRect, 15f, 15f, accentPaint);

                if (!c.builtIn) {
                    slashPaint.setColor(withAlpha(WolverineTheme.CRIMSON_BRIGHT, Math.round(210 * itemAlpha)));
                    canvas.drawCircle(c.rect.right - 10f, c.rect.top + 10f, 3.6f, slashPaint);
                }
            } else {
                canvas.drawCircle(c.cx, c.cy + 3f, c.r, shadowPaint);
                fillPaint.setColor(c.pressed
                        ? Color.argb(Math.min(240, Math.round(210 * itemAlpha)), 205, 32, 38)
                        : Color.argb(Math.round(172 * itemAlpha), 14, 18, 28));
                canvas.drawCircle(c.cx, c.cy, c.r, fillPaint);

                rimPaint.setStrokeWidth(c.kind == KIND_STICK ? 3.2f : 2.8f);
                rimPaint.setColor(c.pressed
                        ? WolverineTheme.AMBER_CLAW
                        : withAlpha(WolverineTheme.ADAMANTIUM, Math.round(175 * itemAlpha)));
                canvas.drawCircle(c.cx, c.cy, c.r, rimPaint);

                accentPaint.setStrokeWidth(1.8f);
                accentPaint.setColor(withAlpha(c.pressed ? WolverineTheme.AMBER_CLAW : c.accentColor,
                        Math.round((c.kind == KIND_STICK ? 125 : 165) * itemAlpha)));
                canvas.drawCircle(c.cx, c.cy, c.r * 0.88f, accentPaint);

                if (c.kind == KIND_STICK) {
                    rimPaint.setStrokeWidth(2f);
                    rimPaint.setColor(withAlpha(WolverineTheme.CRIMSON_BRIGHT, Math.round(170 * itemAlpha)));
                    float rOut = c.r * 0.96f;
                    float rIn = c.r * 0.80f;
                    canvas.drawLine(c.cx, c.cy - rOut, c.cx, c.cy - rIn, rimPaint);
                    canvas.drawLine(c.cx, c.cy + rIn, c.cx, c.cy + rOut, rimPaint);
                    canvas.drawLine(c.cx - rOut, c.cy, c.cx - rIn, c.cy, rimPaint);
                    canvas.drawLine(c.cx + rIn, c.cy, c.cx + rOut, c.cy, rimPaint);

                    float kx = c.cx + c.vx * c.r * 0.62f;
                    float ky = c.cy - c.vy * c.r * 0.62f;
                    float kr = c.r * 0.40f;
                    fillPaint.setColor(withAlpha(Color.parseColor("#242D3F"), a255));
                    canvas.drawCircle(kx, ky, kr, fillPaint);
                    rimPaint.setColor(withAlpha(c.pressed ? WolverineTheme.AMBER_CLAW : WolverineTheme.ADAMANTIUM, a255));
                    rimPaint.setStrokeWidth(2.4f);
                    canvas.drawCircle(kx, ky, kr, rimPaint);
                    if (c.index == 1) {
                        WolverineIcons.drawIcon(canvas, WolverineIcons.ICON_TARGET, kx, ky, kr * 0.62f,
                                WolverineTheme.ADAMANTIUM, WolverineTheme.CRIMSON_BRIGHT,
                                Math.round(215 * itemAlpha), c.pressed);
                    } else {
                        WolverineTheme.drawClawSlashes(canvas, kx, ky, kr * 1.1f, Math.round(210 * itemAlpha), 18f);
                    }
                } else if (!c.builtIn) {
                    slashPaint.setColor(withAlpha(WolverineTheme.AMBER_CLAW, Math.round(220 * itemAlpha)));
                    canvas.drawCircle(c.cx + c.r * 0.62f, c.cy - c.r * 0.62f, 3.6f, slashPaint);
                }
            }

            // Custom vector icon + compact key label or D-Pad chevron
            if (c.kind != KIND_STICK) {
                if (c.id.startsWith("dpad_")) {
                    drawDpadArrow(canvas, c, Math.round(235 * itemAlpha));
                } else {
                    String iconId = WolverineIcons.resolveIcon(c.icon, c.id, c.mask, c.trigL, c.trigR);
                    boolean hasIcon = !WolverineIcons.ICON_NONE.equals(iconId);
                    int textAlpha = Math.round(240 * itemAlpha);
                    if (hasIcon && !c.rect.isEmpty()) {
                        float ph = c.rect.height();
                        float ix = c.rect.left + ph * 0.56f;
                        float iy = c.cy;
                        float ir = ph * 0.31f;
                        WolverineIcons.drawIcon(canvas, iconId, ix, iy, ir,
                                WolverineTheme.TEXT_PRIMARY, c.accentColor,
                                Math.round(238 * itemAlpha), c.pressed);

                        String lbl = c.label != null ? c.label : "";
                        float areaLeft = ix + ir + ph * 0.10f;
                        float areaRight = c.rect.right - ph * 0.14f;
                        float tx = (areaLeft + areaRight) * 0.5f;
                        float availW = Math.max(12f, areaRight - areaLeft);
                        float len = Math.max(1, lbl.length());
                        float baseSize = Math.min(ph * 0.44f, (availW / (len * 0.58f)));
                        textPaint.setTextSize(clamp(baseSize, u * 0.017f, ph * 0.46f));
                        textPaint.setColor(withAlpha(c.pressed ? Color.WHITE : WolverineTheme.TEXT_PRIMARY, textAlpha));
                        textPaint.setShadowLayer(4f, 0f, 1.5f, Color.BLACK);
                        canvas.drawText(lbl, tx, c.cy + textPaint.getTextSize() * 0.36f, textPaint);
                    } else if (hasIcon) {
                        WolverineIcons.drawIcon(canvas, iconId, c.cx, c.cy - c.r * 0.13f, c.r * 0.43f,
                                WolverineTheme.TEXT_PRIMARY, c.accentColor,
                                Math.round(240 * itemAlpha), c.pressed);

                        String lbl = c.label != null ? c.label : "";
                        float len = Math.max(1, lbl.length());
                        float badgeSize = c.r * (len >= 5 ? 0.25f : (len >= 3 ? 0.30f : 0.34f));
                        textPaint.setTextSize(Math.max(u * 0.016f, badgeSize));
                        textPaint.setColor(withAlpha(c.pressed ? Color.WHITE : WolverineTheme.ADAMANTIUM, textAlpha));
                        textPaint.setShadowLayer(4f, 0f, 1.5f, Color.BLACK);
                        canvas.drawText(lbl, c.cx, c.cy + c.r * 0.70f, textPaint);
                    } else {
                        String lbl = c.label != null ? c.label : "";
                        float len = lbl.length();
                        float baseSize = Math.min(u * 0.036f, c.r * 0.72f);
                        if (len >= 5) baseSize *= 0.66f;
                        else if (len >= 3) baseSize *= 0.80f;
                        textPaint.setTextSize(baseSize * (0.7f + 0.3f * c.scale));
                        textPaint.setColor(withAlpha(c.pressed ? Color.WHITE : WolverineTheme.TEXT_PRIMARY, textAlpha));
                        textPaint.setShadowLayer(4f, 0f, 1.5f, Color.BLACK);
                        canvas.drawText(lbl, c.cx, c.cy + textPaint.getTextSize() * 0.35f, textPaint);
                    }
                }
            }

            if (editMode && c == selectedControl) {
                if (!c.rect.isEmpty()) {
                    tempRect.set(c.rect.left - 7f, c.rect.top - 7f, c.rect.right + 7f, c.rect.bottom + 7f);
                    canvas.drawRoundRect(tempRect, 22f, 22f, selectPaint);
                } else {
                    canvas.drawCircle(c.cx, c.cy, c.r + 7f, selectPaint);
                }
            }
        }
    }

    private void drawDpadArrow(Canvas canvas, Control c, int alpha) {
        slashPaint.setColor(withAlpha(c.pressed ? Color.WHITE : WolverineTheme.ADAMANTIUM, alpha));
        float sz = c.r * 0.42f;
        dpadPath.reset();
        if ("dpad_up".equals(c.id)) {
            dpadPath.moveTo(c.cx, c.cy - sz);
            dpadPath.lineTo(c.cx + sz * 0.85f, c.cy + sz * 0.65f);
            dpadPath.lineTo(c.cx - sz * 0.85f, c.cy + sz * 0.65f);
        } else if ("dpad_down".equals(c.id)) {
            dpadPath.moveTo(c.cx, c.cy + sz);
            dpadPath.lineTo(c.cx + sz * 0.85f, c.cy - sz * 0.65f);
            dpadPath.lineTo(c.cx - sz * 0.85f, c.cy - sz * 0.65f);
        } else if ("dpad_left".equals(c.id)) {
            dpadPath.moveTo(c.cx - sz, c.cy);
            dpadPath.lineTo(c.cx + sz * 0.65f, c.cy - sz * 0.85f);
            dpadPath.lineTo(c.cx + sz * 0.65f, c.cy + sz * 0.85f);
        } else {
            dpadPath.moveTo(c.cx + sz, c.cy);
            dpadPath.lineTo(c.cx - sz * 0.65f, c.cy - sz * 0.85f);
            dpadPath.lineTo(c.cx - sz * 0.65f, c.cy + sz * 0.85f);
        }
        dpadPath.close();
        canvas.drawPath(dpadPath, slashPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (editMode) return handleEditTouch(e);

        int action = e.getActionMasked();
        float slop = Math.min(getWidth(), getHeight()) * 0.028f;

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int idx = e.getActionIndex();
            int pid = e.getPointerId(idx);
            float x = e.getX(idx), y = e.getY(idx);
            Control hit = findTopHit(x, y, slop, false);
            if (hit != null) {
                activeTouches.put(pid, hit);
                applyPress(hit, x, y);
            } else if (swipeCameraEnabled && cameraPointerId == -1 && x >= getWidth() * 0.38f) {
                cameraPointerId = pid;
                camLastX = x;
                camLastY = y;
                camLastTimeMs = e.getEventTime();
                camPendingDx = 0f;
                camPendingDy = 0f;
                camSmoothVxDp = 0f;
                camSmoothVyDp = 0f;
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int pid = e.getPointerId(i);
                float x = e.getX(i), y = e.getY(i);
                Control c = activeTouches.get(pid);
                if (c != null && c.kind == KIND_STICK) {
                    updateStick(c, x, y);
                } else if (pid == cameraPointerId && sink != null) {
                    float dx = x - camLastX;
                    float dy = y - camLastY;
                    camLastX = x;
                    camLastY = y;
                    camPendingDx += dx;
                    camPendingDy += dy;
                    long nowMs = e.getEventTime();
                    long dtMs = Math.max(1L, nowMs - camLastTimeMs);
                    if (dtMs >= 6L || Math.hypot(camPendingDx, camPendingDy) >= 2.0) {
                        float useDx = camPendingDx;
                        float useDy = camPendingDy;
                        camPendingDx = 0f;
                        camPendingDy = 0f;
                        camLastTimeMs = nowMs;

                        float dtSec = clamp(dtMs / 1000f, 0.006f, 0.050f);
                        float density = Math.max(1f, getResources().getDisplayMetrics().density);
                        float vxDp = (useDx / density) / dtSec;
                        float vyDp = (-useDy / density) / dtSec * (cameraInvertY ? -1f : 1f);

                        camSmoothVxDp = camSmoothVxDp * 0.38f + vxDp * 0.62f;
                        camSmoothVyDp = camSmoothVyDp * 0.38f + vyDp * 0.62f;
                        float speed = (float) Math.hypot(camSmoothVxDp, camSmoothVyDp);
                        if (speed < 6f) {
                            sink.onStick(1, 0f, 0f);
                        } else {
                            float refSpeed = 260f / Math.max(0.25f, cameraSensitivity);
                            float norm = clamp(speed / refSpeed, 0f, 1f);
                            float curved = (float) Math.pow(norm, 0.85);
                            float mag = 0.25f + 0.75f * curved;
                            float rx = clamp(mag * (camSmoothVxDp / speed), -1f, 1f);
                            float ry = clamp(mag * (camSmoothVyDp / speed), -1f, 1f);
                            sink.onStick(1, rx, ry);
                        }
                        removeCallbacks(camReset);
                        postDelayed(camReset, 55L);
                    }
                }
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                || action == MotionEvent.ACTION_CANCEL) {
            if (action == MotionEvent.ACTION_CANCEL) {
                releaseAllInputs();
                return true;
            } else {
                int pid = e.getPointerId(e.getActionIndex());
                Control c = activeTouches.get(pid);
                if (c != null) {
                    activeTouches.remove(pid);
                    if (!isControlHeldByAnyPointer(c)) {
                        releaseControl(c);
                    }
                }
                if (pid == cameraPointerId) {
                    cameraPointerId = -1;
                    camSmoothVxDp = 0f;
                    camSmoothVyDp = 0f;
                    camPendingDx = 0f;
                    camPendingDy = 0f;
                    removeCallbacks(camReset);
                    if (sink != null) sink.onStick(1, 0f, 0f);
                }
            }
        }
        invalidate();
        return true;
    }

    private boolean isControlHeldByAnyPointer(Control target) {
        for (int i = 0; i < activeTouches.size(); i++) {
            if (activeTouches.valueAt(i) == target) return true;
        }
        return false;
    }

    private boolean handleEditTouch(MotionEvent e) {
        int action = e.getActionMasked();
        float slop = Math.min(getWidth(), getHeight()) * 0.025f;
        if (action == MotionEvent.ACTION_DOWN) {
            float x = e.getX(0), y = e.getY(0);
            Control hit = findTopHit(x, y, slop, true);
            if (hit != null) {
                selectedControl = hit;
                dragPointerId = e.getPointerId(0);
                dragOffsetX = hit.cx - x;
                dragOffsetY = hit.cy - y;
                if (editListener != null) editListener.onSelectionChanged(selectedControl);
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_MOVE && dragPointerId != -1 && selectedControl != null) {
            int ptrIdx = e.findPointerIndex(dragPointerId);
            if (ptrIdx >= 0 && getWidth() > 0 && getHeight() > 0) {
                float x = e.getX(ptrIdx) + dragOffsetX;
                float y = e.getY(ptrIdx) + dragOffsetY;
                selectedControl.nx = clamp(x / getWidth(), 0.04f, 0.96f);
                selectedControl.ny = clamp(y / getHeight(), 0.05f, 0.95f);
                layoutControls(getWidth(), getHeight());
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (dragPointerId != -1 && editListener != null) editListener.onLayoutModified();
            dragPointerId = -1;
        }
        return true;
    }

    private Control findTopHit(float x, float y, float slop, boolean includeHidden) {
        // Iterate backwards so added/topmost buttons receive hits first
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (!includeHidden && !c.visible) continue;
            if (c.hit(x, y, slop)) return c;
        }
        return null;
    }

    private static boolean isComboButton(Control c) {
        if (c == null || c.kind != KIND_BTN) return false;
        boolean hasModifier = (c.mask & LB) != 0 || c.trigL || c.trigR;
        boolean hasAction = (c.mask & ~LB) != 0;
        return hasModifier && hasAction;
    }

    private void applyPress(Control c, float x, float y) {
        c.pressed = true;
        if (c.kind == KIND_BTN) {
            cancelControlCallbacks(c);
            c.pressStartMs = SystemClock.uptimeMillis();
            if (isComboButton(c)) {
                c.liveMask = c.mask & LB;
                c.liveTrigL = c.trigL;
                c.liveTrigR = c.trigR;
                syncNativeButtons();
                c.comboStageRunnable = () -> {
                    c.comboStageRunnable = null;
                    if (!c.pressed && c.releaseHoldRunnable == null) return;
                    c.liveMask = c.mask;
                    c.liveTrigL = c.trigL;
                    c.liveTrigR = c.trigR;
                    syncNativeButtons();
                };
                postDelayed(c.comboStageRunnable, COMBO_LEAD_MS);
            } else {
                c.liveMask = c.mask;
                c.liveTrigL = c.trigL;
                c.liveTrigR = c.trigR;
                syncNativeButtons();
            }
        } else if (c.kind == KIND_STICK) {
            updateStick(c, x, y);
        }
    }

    private void updateStick(Control c, float x, float y) {
        float dx = (x - c.cx) / Math.max(1f, c.r);
        float dy = -(y - c.cy) / Math.max(1f, c.r);
        float len = (float) Math.hypot(dx, dy);
        if (len > 1f) { dx /= len; dy /= len; }
        c.vx = dx; c.vy = dy;
        if (sink != null) sink.onStick(c.index, dx, dy);
    }

    private void releaseControl(Control c) {
        if (!c.pressed) return;
        if (c.kind == KIND_BTN) {
            long elapsed = SystemClock.uptimeMillis() - c.pressStartMs;
            boolean combo = isComboButton(c);
            long minHold = combo ? MIN_COMBO_HOLD_MS : MIN_TAP_HOLD_MS;
            long waitMs = Math.max(0L, minHold - elapsed);
            Runnable finishRelease = () -> {
                c.releaseHoldRunnable = null;
                if (combo) {
                    c.liveMask = c.mask & LB;
                    syncNativeButtons();
                    c.comboTailRunnable = () -> {
                        c.comboTailRunnable = null;
                        c.liveMask = 0;
                        c.liveTrigL = false;
                        c.liveTrigR = false;
                        c.pressed = false;
                        syncNativeButtons();
                        invalidate();
                    };
                    postDelayed(c.comboTailRunnable, COMBO_LEAD_MS);
                } else {
                    c.liveMask = 0;
                    c.liveTrigL = false;
                    c.liveTrigR = false;
                    c.pressed = false;
                    syncNativeButtons();
                    invalidate();
                }
            };
            if (waitMs == 0L) {
                finishRelease.run();
            } else {
                c.releaseHoldRunnable = finishRelease;
                postDelayed(finishRelease, waitMs);
            }
        } else if (c.kind == KIND_STICK) {
            c.pressed = false;
            c.vx = 0f; c.vy = 0f;
            if (sink != null) sink.onStick(c.index, 0f, 0f);
        }
    }

    private void syncNativeButtons() {
        int nextButtons = 0;
        boolean nextTrigL = false;
        boolean nextTrigR = false;
        for (Control c : controls) {
            if (c.kind != KIND_BTN) continue;
            nextButtons |= c.liveMask;
            if (c.liveTrigL) nextTrigL = true;
            if (c.liveTrigR) nextTrigR = true;
        }
        if (sink == null) {
            lastSentButtons = nextButtons;
            lastSentTrigL = nextTrigL;
            lastSentTrigR = nextTrigR;
            return;
        }
        int changed = nextButtons ^ lastSentButtons;
        if (changed != 0) {
            for (int bit = 0; bit < 16; bit++) {
                int bm = 1 << bit;
                if ((changed & bm) != 0) {
                    sink.onButton(bm, (nextButtons & bm) != 0);
                }
            }
            lastSentButtons = nextButtons;
        }
        if (nextTrigL != lastSentTrigL) {
            lastSentTrigL = nextTrigL;
            sink.onTrigger(0, nextTrigL ? 1.0f : 0.0f);
        }
        if (nextTrigR != lastSentTrigR) {
            lastSentTrigR = nextTrigR;
            sink.onTrigger(1, nextTrigR ? 1.0f : 0.0f);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
