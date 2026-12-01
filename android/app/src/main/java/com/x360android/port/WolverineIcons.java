package com.x360android.port;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

public final class WolverineIcons {
    private WolverineIcons() {}

    public static final String ICON_AUTO = "auto";
    public static final String ICON_NONE = "none";

    public static final String ICON_CLAW_SLASH = "claw_slash";
    public static final String ICON_CLAW_CROSS = "claw_cross";
    public static final String ICON_JUMP = "jump";
    public static final String ICON_GRAB = "grab";
    public static final String ICON_RAGE = "rage";
    public static final String ICON_LUNGE = "lunge";
    public static final String ICON_TARGET = "target";
    public static final String ICON_SHIELD = "shield";
    public static final String ICON_FERAL_EYE = "feral_eye";
    public static final String ICON_CYCLONE = "cyclone";
    public static final String ICON_SKULL = "skull";
    public static final String ICON_DASH = "dash";
    public static final String ICON_PAUSE = "pause";
    public static final String ICON_MENU = "menu";

    public static final String[] ALL_ICONS = {
            ICON_CLAW_SLASH,
            ICON_CLAW_CROSS,
            ICON_JUMP,
            ICON_GRAB,
            ICON_RAGE,
            ICON_LUNGE,
            ICON_TARGET,
            ICON_SHIELD,
            ICON_FERAL_EYE,
            ICON_CYCLONE,
            ICON_SKULL,
            ICON_DASH,
            ICON_PAUSE,
            ICON_MENU,
            ICON_NONE
    };

    private static final Paint FILL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint STROKE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint SHADOW_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF RECT = new RectF();

    static {
        FILL_PAINT.setStyle(Paint.Style.FILL);
        STROKE_PAINT.setStyle(Paint.Style.STROKE);
        STROKE_PAINT.setStrokeCap(Paint.Cap.ROUND);
        STROKE_PAINT.setStrokeJoin(Paint.Join.ROUND);
        SHADOW_PAINT.setStyle(Paint.Style.FILL);
    }

    public static String getDisplayName(String iconId) {
        if (iconId == null || iconId.isEmpty() || ICON_AUTO.equals(iconId)) return "Auto";
        switch (iconId) {
            case ICON_CLAW_SLASH: return "Slash";
            case ICON_CLAW_CROSS: return "Heavy X";
            case ICON_JUMP: return "Jump";
            case ICON_GRAB: return "Grab";
            case ICON_RAGE: return "Fury";
            case ICON_LUNGE: return "Lunge";
            case ICON_TARGET: return "Target";
            case ICON_SHIELD: return "Guard";
            case ICON_FERAL_EYE: return "Feral";
            case ICON_CYCLONE: return "Cyclone";
            case ICON_SKULL: return "Berserk";
            case ICON_DASH: return "Evade";
            case ICON_PAUSE: return "Pause";
            case ICON_MENU: return "Tag";
            case ICON_NONE: return "Text Only";
            default: return "Icon";
        }
    }

    public static String resolveIcon(String explicitIcon, String id, int mask, boolean trigL, boolean trigR) {
        if (explicitIcon != null && !explicitIcon.isEmpty() && !ICON_AUTO.equalsIgnoreCase(explicitIcon)) {
            return explicitIcon;
        }
        return inferDefaultIcon(id, mask, trigL, trigR);
    }

    public static String inferDefaultIcon(String id, int mask, boolean trigL, boolean trigR) {
        if (id != null) {
            switch (id) {
                case "btn_x": return ICON_CLAW_SLASH;
                case "btn_y": return ICON_CLAW_CROSS;
                case "btn_a": return ICON_JUMP;
                case "btn_b": return ICON_GRAB;
                case "btn_lb": return ICON_RAGE;
                case "btn_rb": return ICON_LUNGE;
                case "trig_lt": return ICON_TARGET;
                case "trig_rt": return ICON_SHIELD;
                case "btn_start": return ICON_PAUSE;
                case "btn_back": return ICON_MENU;
                default: break;
            }
        }
        boolean hasLb = (mask & TouchControllerView.LB) != 0;
        if (hasLb && (mask & TouchControllerView.X) != 0) return ICON_CYCLONE;
        if (hasLb && (mask & TouchControllerView.Y) != 0) return ICON_CLAW_CROSS;
        if (hasLb && (mask & TouchControllerView.B) != 0) return ICON_CYCLONE;
        if (hasLb && (mask & TouchControllerView.A) != 0) return ICON_SKULL;
        if (trigL && (mask & TouchControllerView.RB) != 0) return ICON_LUNGE;
        if (trigR && (mask & TouchControllerView.A) != 0) return ICON_DASH;

        if ((mask & TouchControllerView.L3) != 0) return ICON_FERAL_EYE;
        if ((mask & TouchControllerView.R3) != 0) return ICON_TARGET;
        if ((mask & TouchControllerView.X) != 0) return ICON_CLAW_SLASH;
        if ((mask & TouchControllerView.Y) != 0) return ICON_CLAW_CROSS;
        if ((mask & TouchControllerView.A) != 0) return ICON_JUMP;
        if ((mask & TouchControllerView.B) != 0) return ICON_GRAB;
        if ((mask & TouchControllerView.LB) != 0) return ICON_RAGE;
        if ((mask & TouchControllerView.RB) != 0) return ICON_LUNGE;
        if (trigL) return ICON_TARGET;
        if (trigR) return ICON_SHIELD;
        if ((mask & TouchControllerView.START) != 0) return ICON_PAUSE;
        if ((mask & TouchControllerView.BACK) != 0) return ICON_MENU;
        return ICON_CLAW_SLASH;
    }

    public static void drawIcon(Canvas canvas, String iconId, float cx, float cy, float r,
                                int primaryColor, int accentColor, int alpha, boolean pressed) {
        if (iconId == null || ICON_NONE.equals(iconId) || r <= 2f || alpha <= 0) return;

        int mainCol = withAlpha(pressed ? Color.WHITE : primaryColor, alpha);
        int hotCol = withAlpha(pressed ? WolverineTheme.AMBER_CLAW : accentColor, alpha);
        int darkCol = Color.argb(Math.round(alpha * 0.72f), 6, 8, 12);

        FILL_PAINT.setColor(mainCol);
        STROKE_PAINT.setColor(mainCol);
        SHADOW_PAINT.setColor(darkCol);

        canvas.save();
        canvas.translate(cx, cy);

        switch (iconId) {
            case ICON_CLAW_SLASH:
                drawClawSlashIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_CLAW_CROSS:
                drawClawCrossIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_JUMP:
                drawJumpIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_GRAB:
                drawGrabIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_RAGE:
                drawRageIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_LUNGE:
                drawLungeIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_TARGET:
                drawTargetIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_SHIELD:
                drawShieldIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_FERAL_EYE:
                drawFeralEyeIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_CYCLONE:
                drawCycloneIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_SKULL:
                drawSkullIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_DASH:
                drawDashIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_PAUSE:
                drawPauseIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            case ICON_MENU:
                drawMenuIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
            default:
                drawClawSlashIcon(canvas, r, mainCol, hotCol, darkCol);
                break;
        }
        canvas.restore();
    }

    private static void drawClawSlashIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        c.save();
        c.rotate(20f);
        float sp = r * 0.42f;
        for (int i = -1; i <= 1; i++) {
            float x = i * sp;
            float len = (i == 0) ? r * 0.96f : r * 0.80f;
            float hw = (i == 0) ? r * 0.12f : r * 0.10f;
            PATH.reset();
            PATH.moveTo(x, -len);
            PATH.quadTo(x + hw * 1.1f, -len * 0.05f, x + hw * 0.42f, len);
            PATH.lineTo(x - hw * 0.42f, len);
            PATH.quadTo(x - hw * 1.1f, -len * 0.05f, x, -len);
            PATH.close();

            c.save();
            c.translate(1.5f, 2f);
            SHADOW_PAINT.setColor(darkCol);
            c.drawPath(PATH, SHADOW_PAINT);
            c.restore();

            FILL_PAINT.setColor(i == 0 ? mainCol : hotCol);
            c.drawPath(PATH, FILL_PAINT);
        }
        c.restore();
    }

    private static void drawClawCrossIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        for (int pass = 0; pass < 2; pass++) {
            c.save();
            c.rotate(pass == 0 ? 34f : -34f);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * r * 0.18f;
                PATH.reset();
                PATH.moveTo(x, -r * 0.92f);
                PATH.lineTo(x + r * 0.10f, 0f);
                PATH.lineTo(x + r * 0.04f, r * 0.92f);
                PATH.lineTo(x - r * 0.04f, r * 0.92f);
                PATH.lineTo(x - r * 0.10f, 0f);
                PATH.close();

                c.save();
                c.translate(1.2f, 1.8f);
                SHADOW_PAINT.setColor(darkCol);
                c.drawPath(PATH, SHADOW_PAINT);
                c.restore();

                FILL_PAINT.setColor(pass == 0 ? mainCol : hotCol);
                c.drawPath(PATH, FILL_PAINT);
            }
            c.restore();
        }
    }

    private static void drawJumpIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        for (int i = 0; i < 2; i++) {
            float yOff = (i == 0) ? -r * 0.24f : r * 0.28f;
            float w = (i == 0) ? r * 0.78f : r * 0.62f;
            float h = r * 0.42f;
            PATH.reset();
            PATH.moveTo(0f, yOff - h);
            PATH.lineTo(w, yOff + h * 0.35f);
            PATH.lineTo(w * 0.62f, yOff + h * 0.62f);
            PATH.lineTo(0f, yOff - h * 0.22f);
            PATH.lineTo(-w * 0.62f, yOff + h * 0.62f);
            PATH.lineTo(-w, yOff + h * 0.35f);
            PATH.close();

            c.save();
            c.translate(1.2f, 2f);
            SHADOW_PAINT.setColor(darkCol);
            c.drawPath(PATH, SHADOW_PAINT);
            c.restore();

            FILL_PAINT.setColor(i == 0 ? mainCol : hotCol);
            c.drawPath(PATH, FILL_PAINT);
        }
    }

    private static void drawGrabIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        // Stylized Wolverine gauntlet knuckles + curved grappling claw prongs
        RECT.set(-r * 0.56f, -r * 0.06f, r * 0.56f, r * 0.68f);
        FILL_PAINT.setColor(darkCol);
        c.drawRoundRect(new RectF(RECT.left + 1.5f, RECT.top + 2f, RECT.right + 1.5f, RECT.bottom + 2f),
                r * 0.22f, r * 0.22f, FILL_PAINT);
        FILL_PAINT.setColor(hotCol);
        c.drawRoundRect(RECT, r * 0.22f, r * 0.22f, FILL_PAINT);

        STROKE_PAINT.setStrokeWidth(Math.max(2.2f, r * 0.16f));
        STROKE_PAINT.setColor(mainCol);
        float[] xs = {-r * 0.40f, -r * 0.13f, r * 0.14f, r * 0.40f};
        for (float x : xs) {
            PATH.reset();
            PATH.moveTo(x, -r * 0.04f);
            PATH.quadTo(x * 1.08f, -r * 0.65f, x * 0.80f, -r * 0.78f);
            c.drawPath(PATH, STROKE_PAINT);
        }
        // Horizontal knuckle plate band
        FILL_PAINT.setColor(mainCol);
        RECT.set(-r * 0.58f, r * 0.04f, r * 0.58f, r * 0.26f);
        c.drawRoundRect(RECT, r * 0.10f, r * 0.10f, FILL_PAINT);
    }

    private static void drawRageIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        PATH.reset();
        PATH.moveTo(r * 0.16f, -r * 0.92f);
        PATH.lineTo(-r * 0.48f, r * 0.04f);
        PATH.lineTo(-r * 0.04f, r * 0.04f);
        PATH.lineTo(-r * 0.24f, r * 0.92f);
        PATH.lineTo(r * 0.50f, -r * 0.10f);
        PATH.lineTo(r * 0.06f, -r * 0.10f);
        PATH.close();

        c.save();
        c.translate(1.5f, 2f);
        SHADOW_PAINT.setColor(darkCol);
        c.drawPath(PATH, SHADOW_PAINT);
        c.restore();

        FILL_PAINT.setColor(hotCol);
        c.drawPath(PATH, FILL_PAINT);

        STROKE_PAINT.setStrokeWidth(Math.max(1.5f, r * 0.10f));
        STROKE_PAINT.setColor(mainCol);
        c.drawPath(PATH, STROKE_PAINT);
    }

    private static void drawLungeIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        // Predator forward spear + speed claw trails
        PATH.reset();
        PATH.moveTo(r * 0.88f, 0f);
        PATH.lineTo(-r * 0.18f, -r * 0.66f);
        PATH.lineTo(r * 0.06f, -r * 0.18f);
        PATH.lineTo(-r * 0.84f, -r * 0.18f);
        PATH.lineTo(-r * 0.66f, 0f);
        PATH.lineTo(-r * 0.84f, r * 0.18f);
        PATH.lineTo(r * 0.06f, r * 0.18f);
        PATH.lineTo(-r * 0.18f, r * 0.66f);
        PATH.close();

        c.save();
        c.translate(1.5f, 2f);
        SHADOW_PAINT.setColor(darkCol);
        c.drawPath(PATH, SHADOW_PAINT);
        c.restore();

        FILL_PAINT.setColor(mainCol);
        c.drawPath(PATH, FILL_PAINT);

        STROKE_PAINT.setStrokeWidth(Math.max(1.8f, r * 0.13f));
        STROKE_PAINT.setColor(hotCol);
        c.drawLine(-r * 0.84f, -r * 0.44f, -r * 0.34f, -r * 0.44f, STROKE_PAINT);
        c.drawLine(-r * 0.84f, r * 0.44f, -r * 0.34f, r * 0.44f, STROKE_PAINT);
    }

    private static void drawTargetIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        float sw = Math.max(2f, r * 0.14f);
        STROKE_PAINT.setStrokeWidth(sw);
        STROKE_PAINT.setColor(darkCol);
        c.drawCircle(1.5f, 2f, r * 0.58f, STROKE_PAINT);

        STROKE_PAINT.setColor(mainCol);
        c.drawCircle(0f, 0f, r * 0.58f, STROKE_PAINT);

        STROKE_PAINT.setColor(hotCol);
        c.drawLine(0f, -r * 0.90f, 0f, -r * 0.36f, STROKE_PAINT);
        c.drawLine(0f, r * 0.36f, 0f, r * 0.90f, STROKE_PAINT);
        c.drawLine(-r * 0.90f, 0f, -r * 0.36f, 0f, STROKE_PAINT);
        c.drawLine(r * 0.36f, 0f, r * 0.90f, 0f, STROKE_PAINT);

        FILL_PAINT.setColor(hotCol);
        c.drawCircle(0f, 0f, r * 0.18f, FILL_PAINT);
    }

    private static void drawShieldIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        PATH.reset();
        PATH.moveTo(0f, -r * 0.86f);
        PATH.lineTo(r * 0.72f, -r * 0.54f);
        PATH.lineTo(r * 0.62f, r * 0.24f);
        PATH.lineTo(0f, r * 0.88f);
        PATH.lineTo(-r * 0.62f, r * 0.24f);
        PATH.lineTo(-r * 0.72f, -r * 0.54f);
        PATH.close();

        c.save();
        c.translate(1.5f, 2f);
        SHADOW_PAINT.setColor(darkCol);
        c.drawPath(PATH, SHADOW_PAINT);
        c.restore();

        STROKE_PAINT.setStrokeWidth(Math.max(2f, r * 0.15f));
        STROKE_PAINT.setColor(mainCol);
        c.drawPath(PATH, STROKE_PAINT);

        // Inner X-slash badge
        STROKE_PAINT.setColor(hotCol);
        c.drawLine(-r * 0.28f, -r * 0.28f, r * 0.28f, r * 0.28f, STROKE_PAINT);
        c.drawLine(r * 0.28f, -r * 0.28f, -r * 0.28f, r * 0.28f, STROKE_PAINT);
    }

    private static void drawFeralEyeIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        PATH.reset();
        PATH.moveTo(-r * 0.88f, 0f);
        PATH.quadTo(0f, -r * 0.82f, r * 0.88f, 0f);
        PATH.quadTo(0f, r * 0.82f, -r * 0.88f, 0f);
        PATH.close();

        c.save();
        c.translate(1.2f, 2f);
        SHADOW_PAINT.setColor(darkCol);
        c.drawPath(PATH, SHADOW_PAINT);
        c.restore();

        STROKE_PAINT.setStrokeWidth(Math.max(2f, r * 0.14f));
        STROKE_PAINT.setColor(mainCol);
        c.drawPath(PATH, STROKE_PAINT);

        FILL_PAINT.setColor(hotCol);
        c.drawCircle(0f, 0f, r * 0.34f, FILL_PAINT);

        // Vertical beast slit pupil
        FILL_PAINT.setColor(darkCol);
        PATH.reset();
        PATH.moveTo(0f, -r * 0.30f);
        PATH.quadTo(r * 0.11f, 0f, 0f, r * 0.30f);
        PATH.quadTo(-r * 0.11f, 0f, 0f, -r * 0.30f);
        PATH.close();
        c.drawPath(PATH, FILL_PAINT);
    }

    private static void drawCycloneIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        for (int i = 0; i < 3; i++) {
            c.save();
            c.rotate(i * 120f);
            PATH.reset();
            PATH.moveTo(0f, -r * 0.18f);
            PATH.quadTo(r * 0.72f, -r * 0.85f, r * 0.84f, -r * 0.10f);
            PATH.quadTo(r * 0.45f, -r * 0.36f, r * 0.14f, -r * 0.04f);
            PATH.close();

            FILL_PAINT.setColor(i == 0 ? hotCol : mainCol);
            c.drawPath(PATH, FILL_PAINT);
            c.restore();
        }
        FILL_PAINT.setColor(hotCol);
        c.drawCircle(0f, 0f, r * 0.22f, FILL_PAINT);
        STROKE_PAINT.setStrokeWidth(Math.max(1.6f, r * 0.10f));
        STROKE_PAINT.setColor(darkCol);
        c.drawCircle(0f, 0f, r * 0.22f, STROKE_PAINT);
    }

    private static void drawSkullIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        // Cranium
        RECT.set(-r * 0.64f, -r * 0.80f, r * 0.64f, r * 0.34f);
        FILL_PAINT.setColor(darkCol);
        c.drawRoundRect(new RectF(RECT.left + 1.5f, RECT.top + 2f, RECT.right + 1.5f, RECT.bottom + 2f),
                r * 0.45f, r * 0.45f, FILL_PAINT);
        FILL_PAINT.setColor(mainCol);
        c.drawRoundRect(RECT, r * 0.45f, r * 0.45f, FILL_PAINT);

        // Jaw
        RECT.set(-r * 0.38f, r * 0.18f, r * 0.38f, r * 0.78f);
        c.drawRoundRect(RECT, r * 0.12f, r * 0.12f, FILL_PAINT);

        // Eye sockets
        FILL_PAINT.setColor(hotCol);
        c.drawCircle(-r * 0.26f, -r * 0.14f, r * 0.16f, FILL_PAINT);
        c.drawCircle(r * 0.26f, -r * 0.14f, r * 0.16f, FILL_PAINT);

        // Jaw teeth cuts
        STROKE_PAINT.setColor(darkCol);
        STROKE_PAINT.setStrokeWidth(Math.max(1.5f, r * 0.10f));
        c.drawLine(-r * 0.14f, r * 0.42f, -r * 0.14f, r * 0.76f, STROKE_PAINT);
        c.drawLine(r * 0.14f, r * 0.42f, r * 0.14f, r * 0.76f, STROKE_PAINT);
    }

    private static void drawDashIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        for (int i = 0; i < 2; i++) {
            float xOff = (i == 0) ? r * 0.24f : -r * 0.30f;
            float w = r * 0.46f;
            float h = r * 0.66f;
            PATH.reset();
            PATH.moveTo(xOff + w, 0f);
            PATH.lineTo(xOff - w * 0.35f, -h);
            PATH.lineTo(xOff - w * 0.65f, -h * 0.65f);
            PATH.lineTo(xOff + w * 0.24f, 0f);
            PATH.lineTo(xOff - w * 0.65f, h * 0.65f);
            PATH.lineTo(xOff - w * 0.35f, h);
            PATH.close();

            c.save();
            c.translate(1.2f, 2f);
            SHADOW_PAINT.setColor(darkCol);
            c.drawPath(PATH, SHADOW_PAINT);
            c.restore();

            FILL_PAINT.setColor(i == 0 ? mainCol : hotCol);
            c.drawPath(PATH, FILL_PAINT);
        }
    }

    private static void drawPauseIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        float bw = r * 0.24f;
        float bh = r * 0.72f;
        float gap = r * 0.22f;

        FILL_PAINT.setColor(darkCol);
        c.drawRoundRect(new RectF(-gap - bw + 1.5f, -bh + 2f, -gap + 1.5f, bh + 2f), bw * 0.3f, bw * 0.3f, FILL_PAINT);
        c.drawRoundRect(new RectF(gap + 1.5f, -bh + 2f, gap + bw + 1.5f, bh + 2f), bw * 0.3f, bw * 0.3f, FILL_PAINT);

        FILL_PAINT.setColor(mainCol);
        c.drawRoundRect(new RectF(-gap - bw, -bh, -gap, bh), bw * 0.3f, bw * 0.3f, FILL_PAINT);
        FILL_PAINT.setColor(hotCol);
        c.drawRoundRect(new RectF(gap, -bh, gap + bw, bh), bw * 0.3f, bw * 0.3f, FILL_PAINT);
    }

    private static void drawMenuIcon(Canvas c, float r, int mainCol, int hotCol, int darkCol) {
        // Weapon-X dog tag plate + 3 bars
        RECT.set(-r * 0.74f, -r * 0.56f, r * 0.74f, r * 0.56f);
        STROKE_PAINT.setStrokeWidth(Math.max(1.8f, r * 0.13f));
        STROKE_PAINT.setColor(mainCol);
        c.drawRoundRect(RECT, r * 0.20f, r * 0.20f, STROKE_PAINT);

        STROKE_PAINT.setStrokeWidth(Math.max(1.8f, r * 0.14f));
        STROKE_PAINT.setColor(hotCol);
        c.drawLine(-r * 0.42f, -r * 0.24f, r * 0.42f, -r * 0.24f, STROKE_PAINT);
        c.drawLine(-r * 0.42f, 0f, r * 0.42f, 0f, STROKE_PAINT);
        c.drawLine(-r * 0.42f, r * 0.24f, r * 0.42f, r * 0.24f, STROKE_PAINT);
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }
}
