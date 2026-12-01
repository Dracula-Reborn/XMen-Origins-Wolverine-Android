package com.x360android.port;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

public class ShaderLoadingView extends View {
    private static final String[] TIPS = {
            "Pre-compiling Vulkan pipelines before start prevents mid-combat shader stutter.",
            "Pure FP32 shaders + 1x MSAA keep blue depth fog crisp and frame pacing at 60 FPS.",
            "Tap the top-left Controls button anytime in-game to add L3/R3, combos, or move buttons.",
            "Compiled driver caches persist automatically across restarts for near-instant boots."
    };

    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emblemPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint phasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pctPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint countPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap iconBitmap;
    private BitmapShader iconShader;
    private final Matrix iconMatrix = new Matrix();
    private final RectF barRect = new RectF();
    private final RectF fillRect = new RectF();

    private final float[] sparkX = new float[28];
    private final float[] sparkY = new float[28];
    private final float[] sparkVy = new float[28];
    private final float[] sparkSize = new float[28];
    private boolean sparksInit = false;

    private int phase = 0;
    private int done = 0;
    private int total = 0;
    private float targetFraction = 0.03f;
    private float displayFraction = 0.02f;
    private long startTimeMs = System.currentTimeMillis();
    private boolean fadingOut = false;

    public ShaderLoadingView(Context ctx) {
        super(ctx);
        setClickable(true);
        setFocusable(true);
        iconBitmap = BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher);
        if (iconBitmap != null) {
            iconShader = new BitmapShader(iconBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            emblemPaint.setShader(iconShader);
        }

        gridPaint.setColor(Color.argb(26, 203, 213, 225));
        gridPaint.setStrokeWidth(1.5f);

        ringPaint.setStyle(Paint.Style.STROKE);
        titlePaint.setColor(WolverineTheme.TEXT_PRIMARY);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));

        subPaint.setColor(WolverineTheme.CRIMSON_BRIGHT);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));

        phasePaint.setColor(WolverineTheme.ADAMANTIUM);
        phasePaint.setTextAlign(Paint.Align.LEFT);
        phasePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));

        pctPaint.setColor(WolverineTheme.AMBER_CLAW);
        pctPaint.setTextAlign(Paint.Align.RIGHT);
        pctPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));

        countPaint.setColor(WolverineTheme.TEXT_MUTED);
        countPaint.setTextAlign(Paint.Align.CENTER);

        tipPaint.setColor(Color.argb(190, 148, 163, 184));
        tipPaint.setTextAlign(Paint.Align.CENTER);

        barBgPaint.setColor(Color.parseColor("#0D1017"));
        barBgPaint.setStyle(Paint.Style.FILL);
        barStrokePaint.setColor(Color.parseColor("#475569"));
        barStrokePaint.setStyle(Paint.Style.STROKE);
        barStrokePaint.setStrokeWidth(2.5f);
    }

    public void updateProgress(int phase, int done, int total) {
        this.phase = phase;
        this.done = Math.max(0, done);
        this.total = Math.max(0, total);
        float p;
        switch (phase) {
            case 0:
                p = 0.04f;
                break;
            case 1:
                p = 0.10f;
                break;
            case 2:
                p = 0.12f + 0.23f * safeRatio(done, total);
                break;
            case 3:
                p = 0.35f + 0.60f * safeRatio(done, total);
                break;
            case 4:
                p = 0.96f + 0.03f * safeRatio(done, total);
                break;
            default:
                p = 1.00f;
                break;
        }
        this.targetFraction = Math.max(this.targetFraction, Math.min(1f, p));
    }

    public boolean isFadingOut() {
        return fadingOut;
    }

    public void fadeOutAndHide(final Runnable onDone) {
        if (fadingOut) return;
        fadingOut = true;
        targetFraction = 1f;
        displayFraction = 1f;
        animate().alpha(0f).setDuration(380L).withEndAction(() -> {
            setVisibility(View.GONE);
            if (onDone != null) onDone.run();
        }).start();
    }

    private static float safeRatio(int done, int total) {
        if (total <= 0) return 1f;
        return Math.max(0f, Math.min(1f, (float) done / (float) total));
    }

    private String getPhaseText() {
        switch (phase) {
            case 0:
                return "INITIALIZING VULKAN GPU ENGINE...";
            case 1:
                return "LOADING DRIVER & SHADER STORAGE...";
            case 2:
                return "TRANSLATING XENOS SHADERS...";
            case 3:
                return "PRE-COMPILING VULKAN PIPELINES...";
            case 4:
                return "SAVING ADRENO PIPELINE CACHE...";
            default:
                return "ALL SHADERS COMPILED - STARTING GAME";
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float u = Math.min(w, h);
        long elapsed = System.currentTimeMillis() - startTimeMs;
        float t = elapsed / 1000f;

        if (displayFraction < targetFraction) {
            displayFraction = Math.min(targetFraction,
                    displayFraction + Math.max(0.008f, (targetFraction - displayFraction) * 0.22f));
        }

        // Background radial obsidian -> crimson ember
        bgPaint.setShader(new RadialGradient(
                w * 0.5f, h * 0.36f, Math.max(w, h) * 0.78f,
                new int[]{Color.parseColor("#2A0B11"), Color.parseColor("#111622"), WolverineTheme.BG_OBSIDIAN},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bgPaint);

        // Diagonal Weapon-X steel lattice lines
        float step = Math.max(48f, u * 0.11f);
        for (float x = -h; x < w + h; x += step) {
            canvas.drawLine(x, 0, x + h * 0.65f, h, gridPaint);
        }

        // Drifting ember sparks
        if (!sparksInit) {
            sparksInit = true;
            for (int i = 0; i < sparkX.length; i++) {
                sparkX[i] = ((i * 73 % 100) / 100f) * w;
                sparkY[i] = ((i * 41 % 100) / 100f) * h;
                sparkVy[i] = u * (0.04f + (i % 5) * 0.015f);
                sparkSize[i] = 2.0f + (i % 3) * 1.4f;
            }
        }
        for (int i = 0; i < sparkX.length; i++) {
            float y = (sparkY[i] - (t * sparkVy[i])) % h;
            if (y < 0) y += h;
            float x = sparkX[i] + (float) Math.sin(t * 1.6f + i) * (u * 0.025f);
            int a = 70 + (int) (75f * (0.5f + 0.5f * Math.sin(t * 2.5f + i)));
            sparkPaint.setColor((i % 2 == 0) ? Color.argb(a, 245, 158, 11) : Color.argb(a, 239, 68, 68));
            canvas.drawCircle(x, y, sparkSize[i], sparkPaint);
        }

        // Emblem with Wolverine icon + pulsing crimson glow + adamantium claw slashes
        float embCx = w * 0.5f;
        float embCy = h * 0.27f;
        float embR = u * 0.145f;

        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 3.1f);
        glowPaint.setShader(new RadialGradient(
                embCx, embCy, embR * 1.65f,
                new int[]{Color.argb(Math.round(95 + 50 * pulse), 220, 38, 38), Color.TRANSPARENT},
                new float[]{0.35f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(embCx, embCy, embR * 1.65f, glowPaint);

        if (iconBitmap != null && iconShader != null) {
            float sx = (embR * 2f) / iconBitmap.getWidth();
            float sy = (embR * 2f) / iconBitmap.getHeight();
            iconMatrix.reset();
            iconMatrix.setScale(sx, sy);
            iconMatrix.postTranslate(embCx - embR, embCy - embR);
            iconShader.setLocalMatrix(iconMatrix);
            canvas.drawCircle(embCx, embCy, embR, emblemPaint);
        }

        // Outer beveled adamantium ring
        ringPaint.setColor(WolverineTheme.ADAMANTIUM);
        ringPaint.setStrokeWidth(Math.max(3f, u * 0.008f));
        canvas.drawCircle(embCx, embCy, embR, ringPaint);

        // Animated progress arc around emblem
        ringPaint.setColor(WolverineTheme.CRIMSON_BRIGHT);
        ringPaint.setStrokeWidth(Math.max(3.5f, u * 0.009f));
        RectF arcBounds = new RectF(embCx - embR * 1.14f, embCy - embR * 1.14f,
                embCx + embR * 1.14f, embCy + embR * 1.14f);
        canvas.drawArc(arcBounds, -90f, 360f * displayFraction, false, ringPaint);

        // Claw slashes across emblem corner
        WolverineTheme.drawClawSlashes(canvas, embCx + embR * 0.72f, embCy - embR * 0.52f,
                embR * 1.15f, Math.round(170 + 60 * pulse), 24f);

        // Title & subtitle
        titlePaint.setTextSize(u * 0.068f);
        titlePaint.setShadowLayer(8f, 0f, 3f, Color.BLACK);
        canvas.drawText("X-MEN ORIGINS: WOLVERINE", w * 0.5f, h * 0.50f, titlePaint);

        subPaint.setTextSize(u * 0.030f);
        canvas.drawText("WEAPON X  //  VULKAN SHADER PRE-COMPILER", w * 0.5f, h * 0.56f, subPaint);

        // Progress Bar container
        float barW = Math.min(w * 0.68f, u * 1.25f);
        float barH = Math.max(22f, u * 0.044f);
        float barLeft = (w - barW) * 0.5f;
        float barTop = h * 0.68f;
        barRect.set(barLeft, barTop, barLeft + barW, barTop + barH);

        phasePaint.setTextSize(u * 0.030f);
        pctPaint.setTextSize(u * 0.032f);
        canvas.drawText(getPhaseText(), barLeft, barTop - u * 0.022f, phasePaint);
        canvas.drawText(Math.round(displayFraction * 100f) + "%", barRect.right, barTop - u * 0.022f, pctPaint);

        float rad = barH * 0.42f;
        canvas.drawRoundRect(barRect, rad, rad, barBgPaint);

        float innerPad = 3f;
        float maxFillW = barW - innerPad * 2f;
        float fillW = Math.max(barH * 0.6f, maxFillW * displayFraction);
        fillRect.set(barLeft + innerPad, barTop + innerPad,
                Math.min(barRect.right - innerPad, barLeft + innerPad + fillW),
                barRect.bottom - innerPad);
        barFillPaint.setShader(new LinearGradient(
                barRect.left, barTop, barRect.right, barTop,
                new int[]{WolverineTheme.CRIMSON_DARK, WolverineTheme.CRIMSON_BRIGHT, WolverineTheme.AMBER_CLAW},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(fillRect, rad * 0.8f, rad * 0.8f, barFillPaint);

        // Animated shimmer sweep inside filled bar
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(fillRect, rad * 0.8f, rad * 0.8f, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        float sweepX = barLeft + ((t * barW * 0.65f) % (barW * 1.4f)) - barW * 0.2f;
        shimmerPaint.setShader(new LinearGradient(
                sweepX - 50f, barTop, sweepX + 50f, barTop,
                new int[]{Color.TRANSPARENT, Color.argb(110, 255, 255, 255), Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP));
        canvas.drawRect(fillRect, shimmerPaint);
        canvas.restore();

        canvas.drawRoundRect(barRect, rad, rad, barStrokePaint);

        // Item count + rotating tactical hint
        countPaint.setTextSize(u * 0.027f);
        String detail;
        if (total > 0 && (phase == 2 || phase == 3)) {
            detail = String.format("%d / %d compiled  •  Pre-warming GPU pipeline cache for 60 FPS",
                    Math.min(done, total), total);
        } else if (phase >= 5) {
            detail = "Vulkan pipeline cache verified  •  Entering game...";
        } else {
            detail = "Preparing Weapon-X Vulkan execution environment...";
        }
        canvas.drawText(detail, w * 0.5f, barRect.bottom + u * 0.048f, countPaint);

        tipPaint.setTextSize(u * 0.025f);
        int tipIdx = (int) ((elapsed / 4200L) % TIPS.length);
        canvas.drawText(TIPS[tipIdx], w * 0.5f, h * 0.90f, tipPaint);

        if (getVisibility() == View.VISIBLE && !fadingOut) {
            postInvalidateOnAnimation();
        }
    }
}
