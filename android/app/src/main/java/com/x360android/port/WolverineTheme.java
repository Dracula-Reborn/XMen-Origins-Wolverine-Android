package com.x360android.port;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

public final class WolverineTheme {
    private WolverineTheme() {}

    public static final int BG_OBSIDIAN = Color.parseColor("#080A0F");
    public static final int SURFACE_DARK = Color.parseColor("#11151E");
    public static final int SURFACE_CARD = Color.parseColor("#161B26");
    public static final int SURFACE_ELEVATED = Color.parseColor("#1F2737");
    public static final int STEEL_BORDER = Color.parseColor("#334155");
    public static final int ADAMANTIUM = Color.parseColor("#D8E0EB");
    public static final int ADAMANTIUM_DIM = Color.parseColor("#8B9BB4");
    public static final int CRIMSON = Color.parseColor("#DC2626");
    public static final int CRIMSON_BRIGHT = Color.parseColor("#EF4444");
    public static final int CRIMSON_DARK = Color.parseColor("#7F1D1D");
    public static final int AMBER_CLAW = Color.parseColor("#F59E0B");
    public static final int EMERALD_READY = Color.parseColor("#10B981");
    public static final int TEXT_PRIMARY = Color.parseColor("#F8FAFC");
    public static final int TEXT_MUTED = Color.parseColor("#94A3B8");

    public static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static float dpf(Context ctx, float dp) {
        return dp * ctx.getResources().getDisplayMetrics().density;
    }

    public static GradientDrawable makeCardDrawable(Context ctx, int bgTop, int bgBottom, int borderColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{bgTop, bgBottom});
        gd.setCornerRadius(dpf(ctx, radiusDp));
        gd.setStroke(Math.max(1, dp(ctx, 1.2f)), borderColor);
        return gd;
    }

    public static GradientDrawable makePrimaryButtonDrawable(Context ctx) {
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#E11D48"), CRIMSON, CRIMSON_DARK});
        gd.setCornerRadius(dpf(ctx, 12f));
        gd.setStroke(Math.max(1, dp(ctx, 1.5f)), ADAMANTIUM);
        return gd;
    }

    public static GradientDrawable makeSecondaryButtonDrawable(Context ctx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#232B3B"), Color.parseColor("#141923")});
        gd.setCornerRadius(dpf(ctx, 10f));
        gd.setStroke(Math.max(1, dp(ctx, 1.2f)), strokeColor);
        return gd;
    }

    public static GradientDrawable makePillDrawable(Context ctx, int fillColor, int borderColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dpf(ctx, 20f));
        gd.setStroke(Math.max(1, dp(ctx, 1f)), borderColor);
        return gd;
    }

    /** Draws three tapered diagonal adamantium claw slashes with crimson outer heat. */
    public static void drawClawSlashes(Canvas canvas, float cx, float cy, float size, int alpha, float angleDeg) {
        if (alpha <= 0 || size <= 2f) return;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(angleDeg);

        Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        glowPaint.setStyle(Paint.Style.FILL);
        glowPaint.setColor(Color.argb(Math.round(alpha * 0.42f), 220, 38, 38));

        Paint bladePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bladePaint.setStyle(Paint.Style.FILL);
        bladePaint.setShader(new LinearGradient(
                0f, -size * 0.55f, 0f, size * 0.55f,
                new int[]{
                        Color.argb(Math.round(alpha * 0.85f), 255, 255, 255),
                        Color.argb(alpha, 214, 224, 238),
                        Color.argb(Math.round(alpha * 0.65f), 120, 134, 158)
                },
                new float[]{0f, 0.48f, 1f},
                Shader.TileMode.CLAMP));

        float spacing = size * 0.24f;
        for (int i = -1; i <= 1; i++) {
            float xOff = i * spacing;
            float len = (i == 0) ? size * 0.56f : size * 0.47f;
            float halfW = (i == 0) ? size * 0.048f : size * 0.040f;

            Path glow = new Path();
            glow.moveTo(xOff, -len * 1.07f);
            glow.quadTo(xOff + halfW * 1.8f, -len * 0.1f, xOff + halfW * 0.9f, len * 1.05f);
            glow.lineTo(xOff - halfW * 0.9f, len * 1.05f);
            glow.quadTo(xOff - halfW * 1.8f, -len * 0.1f, xOff, -len * 1.07f);
            glow.close();
            canvas.drawPath(glow, glowPaint);

            Path blade = new Path();
            blade.moveTo(xOff, -len);
            blade.quadTo(xOff + halfW, -len * 0.08f, xOff + halfW * 0.42f, len);
            blade.lineTo(xOff - halfW * 0.42f, len);
            blade.quadTo(xOff - halfW, -len * 0.08f, xOff, -len);
            blade.close();
            canvas.drawPath(blade, bladePaint);
        }
        canvas.restore();
    }

    public static File getShaderRoot(File dataDir) {
        return new File(dataDir, "rex_shader_cache/shaders");
    }

    public static File getShareableShaderDir(File dataDir) {
        return new File(getShaderRoot(dataDir), "shareable");
    }

    /** Seeds bundled pre-verified .xsh/.xpso shader lists into app-owned storage cleanly. */
    public static void seedShaderCacheIfNeeded(Context ctx, File dataDir) {
        if (ctx == null || dataDir == null) return;
        File shareable = getShareableShaderDir(dataDir);
        if (!shareable.exists()) {
            shareable.mkdirs();
        }
        String[] names = {"41560816.xsh", "41560816.fbo.vk.xpso"};
        AssetManager assets = ctx.getAssets();
        for (String name : names) {
            File target = new File(shareable, name);
            try {
                byte[] seedBytes;
                try (InputStream in = assets.open("shader_cache/" + name)) {
                    seedBytes = readAll(in);
                }
                if (seedBytes.length == 0) continue;
                if (!target.exists() || target.length() < seedBytes.length) {
                    File tmp = new File(shareable, name + ".tmp");
                    try (FileOutputStream out = new FileOutputStream(tmp)) {
                        out.write(seedBytes);
                    }
                    if (!tmp.renameTo(target)) {
                        try (FileOutputStream out = new FileOutputStream(target)) {
                            out.write(seedBytes);
                        }
                        tmp.delete();
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    public static class CacheStats {
        public int shaderCount;
        public int pipelineCount;
        public long vkCacheBytes;
    }

    public static CacheStats readShaderCacheStats(Context ctx, File dataDir) {
        CacheStats stats = new CacheStats();
        File shareable = getShareableShaderDir(dataDir);
        File xsh = new File(shareable, "41560816.xsh");
        File xpso = new File(shareable, "41560816.fbo.vk.xpso");
        File vkcache = new File(getShaderRoot(dataDir), "41560816.vkcache");

        if (xsh.exists()) {
            try (FileInputStream fis = new FileInputStream(xsh)) {
                stats.shaderCount = countXshShaders(fis);
            } catch (Exception ignored) {}
        } else if (ctx != null) {
            try (InputStream in = ctx.getAssets().open("shader_cache/41560816.xsh")) {
                stats.shaderCount = countXshShaders(in);
            } catch (Exception ignored) {}
        }

        if (xpso.exists()) {
            long len = xpso.length();
            if (len > 12) stats.pipelineCount = (int) ((len - 12L) / 68L);
        } else if (ctx != null) {
            try (InputStream in = ctx.getAssets().open("shader_cache/41560816.fbo.vk.xpso")) {
                byte[] b = readAll(in);
                if (b.length > 12) stats.pipelineCount = (b.length - 12) / 68;
            } catch (Exception ignored) {}
        }

        if (vkcache.exists()) {
            stats.vkCacheBytes = vkcache.length();
        }
        return stats;
    }

    private static int countXshShaders(InputStream raw) {
        int count = 0;
        try {
            DataInputStream dis = new DataInputStream(raw);
            byte[] hdr = new byte[8];
            dis.readFully(hdr);
            byte[] shHdr = new byte[12];
            while (true) {
                try {
                    dis.readFully(shHdr);
                } catch (EOFException eof) {
                    break;
                }
                int dwAndType = (shHdr[8] & 0xFF)
                        | ((shHdr[9] & 0xFF) << 8)
                        | ((shHdr[10] & 0xFF) << 16)
                        | ((shHdr[11] & 0xFF) << 24);
                int dwordCount = dwAndType & 0x7FFFFFFF;
                long skipBytes = (long) dwordCount * 4L;
                while (skipBytes > 0) {
                    long skipped = dis.skip(skipBytes);
                    if (skipped <= 0) {
                        if (dis.read() == -1) return count;
                        skipBytes--;
                    } else {
                        skipBytes -= skipped;
                    }
                }
                count++;
            }
        } catch (Exception ignored) {}
        return count;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        byte[] buf = new byte[16384];
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }
}
