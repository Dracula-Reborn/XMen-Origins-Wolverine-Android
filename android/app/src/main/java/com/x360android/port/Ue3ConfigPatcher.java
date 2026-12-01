package com.x360android.port;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

public final class Ue3ConfigPatcher {
    private Ue3ConfigPatcher() {}

    public static final class GraphicsOptions {
        public boolean distortion = false;
        public boolean motionBlur = false;
        public boolean depthOfField = false;
        public boolean bloom = true;
        public int maxShadowResolution = 256;
        public int detailMode = 1;

        public GraphicsOptions() {}

        public GraphicsOptions(boolean distortion, boolean motionBlur, boolean depthOfField,
                               boolean bloom, int maxShadowResolution, int detailMode) {
            this.distortion = distortion;
            this.motionBlur = motionBlur;
            this.depthOfField = depthOfField;
            this.bloom = bloom;
            this.maxShadowResolution = clampShadowRes(maxShadowResolution);
            this.detailMode = clampDetailMode(detailMode);
        }

        public boolean isOriginalDefault() {
            return distortion && motionBlur && depthOfField && bloom
                    && maxShadowResolution == 512 && detailMode == 2;
        }
    }

    public static final class PatchResult {
        public final boolean ok;
        public final int keysUpdated;
        public final int byteSize;
        public final String message;

        public PatchResult(boolean ok, int keysUpdated, int byteSize, String message) {
            this.ok = ok;
            this.keysUpdated = keysUpdated;
            this.byteSize = byteSize;
            this.message = message;
        }
    }

    public static GraphicsOptions fromProperties(Properties props) {
        GraphicsOptions opts = new GraphicsOptions();
        if (props == null) return opts;
        opts.distortion = "true".equalsIgnoreCase(props.getProperty("ue3_distortion", "false"));
        opts.motionBlur = "true".equalsIgnoreCase(props.getProperty("ue3_motion_blur", "false"));
        opts.depthOfField = "true".equalsIgnoreCase(props.getProperty("ue3_depth_of_field", "false"));
        opts.bloom = !"false".equalsIgnoreCase(props.getProperty("ue3_bloom", "true"));
        opts.maxShadowResolution = clampShadowRes(parseInt(props.getProperty("ue3_shadow_res", "256"), 256));
        opts.detailMode = clampDetailMode(parseInt(props.getProperty("ue3_detail_mode", "1"), 1));
        return opts;
    }

    public static void writeToProperties(Properties props, GraphicsOptions opts) {
        if (props == null || opts == null) return;
        props.setProperty("ue3_distortion", opts.distortion ? "true" : "false");
        props.setProperty("ue3_motion_blur", opts.motionBlur ? "true" : "false");
        props.setProperty("ue3_depth_of_field", opts.depthOfField ? "true" : "false");
        props.setProperty("ue3_bloom", opts.bloom ? "true" : "false");
        props.setProperty("ue3_shadow_res", String.valueOf(clampShadowRes(opts.maxShadowResolution)));
        props.setProperty("ue3_detail_mode", String.valueOf(clampDetailMode(opts.detailMode)));
    }

    private static int clampShadowRes(int v) {
        if (v >= 448) return 512;
        if (v >= 320) return 384;
        return 256;
    }

    private static int clampDetailMode(int v) {
        return v >= 2 ? 2 : 1;
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }

    // === Lossless UE3 Coalesced_int.bin binary model ===

    private static final class FStr {
        int rawLen;
        byte[] rawBytes;

        FStr(int rawLen, byte[] rawBytes) {
            this.rawLen = rawLen;
            this.rawBytes = rawBytes;
        }

        String asciiString() {
            if (rawLen == 0 || rawBytes == null || rawBytes.length == 0) return "";
            if (rawLen > 0) {
                int count = Math.max(0, rawBytes.length - 1);
                return new String(rawBytes, 0, count, StandardCharsets.ISO_8859_1);
            } else {
                int count = Math.max(0, rawBytes.length - 2);
                return new String(rawBytes, 0, count, StandardCharsets.UTF_16BE);
            }
        }

        static FStr fromAscii(String s) {
            byte[] ascii = s.getBytes(StandardCharsets.US_ASCII);
            byte[] withNull = new byte[ascii.length + 1];
            System.arraycopy(ascii, 0, withNull, 0, ascii.length);
            return new FStr(withNull.length, withNull);
        }
    }

    private static final class PairEntry {
        FStr key;
        FStr value;
    }

    private static final class SectionEntry {
        FStr name;
        final List<PairEntry> pairs = new ArrayList<>();
    }

    private static final class IniFileEntry {
        FStr name;
        final List<SectionEntry> sections = new ArrayList<>();
    }

    private static final class Reader {
        final byte[] data;
        int pos = 0;

        Reader(byte[] data) { this.data = data; }

        int readBEInt() throws Exception {
            if (pos + 4 > data.length) throw new IllegalStateException("Unexpected EOF reading int32");
            int v = ((data[pos] & 0xFF) << 24)
                    | ((data[pos + 1] & 0xFF) << 16)
                    | ((data[pos + 2] & 0xFF) << 8)
                    | (data[pos + 3] & 0xFF);
            pos += 4;
            return v;
        }

        FStr readFStr() throws Exception {
            int rawLen = readBEInt();
            if (rawLen == 0) {
                return new FStr(0, new byte[0]);
            }
            int byteLen = rawLen > 0 ? rawLen : (-rawLen) * 2;
            if (byteLen < 0 || pos + byteLen > data.length) {
                throw new IllegalStateException("Invalid FString length: " + rawLen);
            }
            byte[] payload = new byte[byteLen];
            System.arraycopy(data, pos, payload, 0, byteLen);
            pos += byteLen;
            return new FStr(rawLen, payload);
        }
    }

    private static void writeBEInt(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeFStr(ByteArrayOutputStream out, FStr s) throws Exception {
        writeBEInt(out, s.rawLen);
        if (s.rawBytes != null && s.rawBytes.length > 0) {
            out.write(s.rawBytes);
        }
    }

    public static PatchResult apply(File dataDir, GraphicsOptions opts) {
        if (dataDir == null) {
            return new PatchResult(false, 0, 0, "Missing dataDir");
        }
        if (opts == null) opts = new GraphicsOptions();

        File coalesced = new File(dataDir, "WGame/Localization/Xenon/Coalesced_int.bin");
        File coalescedOrig = new File(dataDir, "WGame/Localization/Xenon/Coalesced_int.bin.orig");
        File toc = new File(dataDir, "WGame/Xbox360TOC.txt");
        File tocOrig = new File(dataDir, "WGame/Xbox360TOC.txt.orig");

        if (!coalesced.exists()) {
            return new PatchResult(false, 0, 0, "Coalesced_int.bin not found yet");
        }

        try {
            if (!coalescedOrig.exists()) {
                copyFile(coalesced, coalescedOrig);
            }
            if (toc.exists() && !tocOrig.exists()) {
                copyFile(toc, tocOrig);
            }

            byte[] origBytes = readAllBytes(coalescedOrig.exists() ? coalescedOrig : coalesced);
            Reader r = new Reader(origBytes);
            int numFiles = r.readBEInt();
            List<IniFileEntry> files = new ArrayList<>(Math.max(0, numFiles));
            for (int f = 0; f < numFiles; f++) {
                IniFileEntry fe = new IniFileEntry();
                fe.name = r.readFStr();
                int numSections = r.readBEInt();
                for (int s = 0; s < numSections; s++) {
                    SectionEntry se = new SectionEntry();
                    se.name = r.readFStr();
                    int numPairs = r.readBEInt();
                    for (int k = 0; k < numPairs; k++) {
                        PairEntry pe = new PairEntry();
                        pe.key = r.readFStr();
                        pe.value = r.readFStr();
                        se.pairs.add(pe);
                    }
                    fe.sections.add(se);
                }
                files.add(fe);
            }
            if (r.pos != origBytes.length) {
                return new PatchResult(false, 0, 0,
                        "Parse length mismatch (" + r.pos + " vs " + origBytes.length + ")");
            }

            int updated = 0;
            String distVal = opts.distortion ? "True" : "False";
            String dropPartVal = opts.distortion ? "False" : "True";
            String mbVal = opts.motionBlur ? "True" : "False";
            String dofVal = opts.depthOfField ? "True" : "False";
            String bloomVal = opts.bloom ? "True" : "False";
            String hqBloomVal = (opts.bloom && clampDetailMode(opts.detailMode) >= 2) ? "True" : "False";
            String shadowVal = String.valueOf(clampShadowRes(opts.maxShadowResolution));
            String detailVal = String.valueOf(clampDetailMode(opts.detailMode));

            for (IniFileEntry fe : files) {
                for (SectionEntry se : fe.sections) {
                    if (!"SystemSettings".equalsIgnoreCase(se.name.asciiString())) continue;
                    for (PairEntry pe : se.pairs) {
                        String key = pe.key.asciiString();
                        String replacement = null;
                        if ("Distortion".equals(key)) replacement = distVal;
                        else if ("DropParticleDistortion".equals(key)) replacement = dropPartVal;
                        else if ("MotionBlur".equals(key)) replacement = mbVal;
                        else if ("DepthOfField".equals(key)) replacement = dofVal;
                        else if ("Bloom".equals(key)) replacement = bloomVal;
                        else if ("UseHighQualityBloom".equals(key)) replacement = hqBloomVal;
                        else if ("MaxShadowResolution".equals(key)) replacement = shadowVal;
                        else if ("DetailMode".equals(key)) replacement = detailVal;

                        if (replacement != null) {
                            pe.value = FStr.fromAscii(replacement);
                            updated++;
                        }
                    }
                }
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream(origBytes.length + 128);
            writeBEInt(bos, files.size());
            for (IniFileEntry fe : files) {
                writeFStr(bos, fe.name);
                writeBEInt(bos, fe.sections.size());
                for (SectionEntry se : fe.sections) {
                    writeFStr(bos, se.name);
                    writeBEInt(bos, se.pairs.size());
                    for (PairEntry pe : se.pairs) {
                        writeFStr(bos, pe.key);
                        writeFStr(bos, pe.value);
                    }
                }
            }
            byte[] newBytes = bos.toByteArray();

            // Write directly (no rename over shell-owned /sdcard file)
            try (FileOutputStream fos = new FileOutputStream(coalesced, false)) {
                fos.write(newBytes);
            }

            if (toc.exists()) {
                byte[] tocBytes = readAllBytes(tocOrig.exists() ? tocOrig : toc);
                String tocStr = new String(tocBytes, StandardCharsets.ISO_8859_1);
                String patchedToc = updateTocSize(tocStr, newBytes.length);
                try (FileOutputStream fos = new FileOutputStream(toc, false)) {
                    fos.write(patchedToc.getBytes(StandardCharsets.ISO_8859_1));
                }
            }

            return new PatchResult(true, updated, newBytes.length,
                    "Patched " + updated + " UE3 settings (" + newBytes.length + " bytes)");
        } catch (Exception e) {
            return new PatchResult(false, 0, 0, "UE3 patch failed: " + e.getMessage());
        }
    }

    private static String updateTocSize(String tocText, int newSize) {
        StringBuilder sb = new StringBuilder(tocText.length() + 16);
        int i = 0;
        int n = tocText.length();
        while (i < n) {
            int nl = tocText.indexOf('\n', i);
            int lineEnd = (nl == -1) ? n : (nl + 1);
            String line = tocText.substring(i, lineEnd);
            if (line.toLowerCase(Locale.ROOT).contains("coalesced_int.bin")) {
                line = line.replaceFirst("^(\\s*)\\d+(\\s+)", "$1" + newSize + "$2");
            }
            sb.append(line);
            i = lineEnd;
        }
        return sb.toString();
    }

    private static void copyFile(File src, File dst) throws Exception {
        byte[] buf = new byte[16384];
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst, false)) {
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static byte[] readAllBytes(File file) throws Exception {
        byte[] out = new byte[(int) file.length()];
        int off = 0;
        try (FileInputStream fis = new FileInputStream(file)) {
            while (off < out.length) {
                int r = fis.read(out, off, out.length - off);
                if (r < 0) break;
                off += r;
            }
        }
        if (off == out.length) return out;
        byte[] trimmed = new byte[off];
        System.arraycopy(out, 0, trimmed, 0, off);
        return trimmed;
    }
}
