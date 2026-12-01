package com.x360android.port;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class GameFileImporter {
    private GameFileImporter() {}

    private static final int BUFFER_SIZE = 256 * 1024;

    public interface ProgressCallback {
        void onStatus(String message);
        void onProgress(String currentFile, int filesDone, int totalFiles, long bytesDone, long totalBytes);
    }

    public static final class ImportResult {
        public final boolean ok;
        public final boolean cancelled;
        public final int filesCopied;
        public final int filesSkipped;
        public final long bytesCopied;
        public final boolean hasDefaultXex;
        public final String message;

        public ImportResult(boolean ok, boolean cancelled, int filesCopied, int filesSkipped,
                            long bytesCopied, boolean hasDefaultXex, String message) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.filesCopied = filesCopied;
            this.filesSkipped = filesSkipped;
            this.bytesCopied = bytesCopied;
            this.hasDefaultXex = hasDefaultXex;
            this.message = message;
        }
    }

    private static final class DocItem {
        final String docId;
        final String relPath;
        final long size;

        DocItem(String docId, String relPath, long size) {
            this.docId = docId;
            this.relPath = relPath;
            this.size = size;
        }
    }

    private static boolean isProtectedRelPath(String relPath) {
        if (relPath == null || relPath.isEmpty()) return true;
        String lower = relPath.replace('\\', '/').toLowerCase(Locale.US);
        while (lower.startsWith("/")) lower = lower.substring(1);
        return lower.equals("settings.properties")
                || lower.equals("controls_layout.json")
                || lower.startsWith("rex_shader_cache/")
                || lower.startsWith("cache/")
                || lower.startsWith("logs/")
                || lower.startsWith("user/")
                || lower.startsWith("metadata/")
                || lower.endsWith(".orig");
    }

    private static String normalizeRelPath(String path) {
        if (path == null) return "";
        String p = path.replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        return p;
    }

    private static boolean isValidRelPath(String relPath) {
        if (relPath == null || relPath.isEmpty()) return false;
        String[] parts = relPath.split("/");
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) return false;
        }
        return true;
    }

    private static void cleanupStaleOrig(File target) {
        if (target == null) return;
        String name = target.getName();
        if ("Coalesced_int.bin".equalsIgnoreCase(name) || "Xbox360TOC.txt".equalsIgnoreCase(name)) {
            File orig = new File(target.getParentFile(), name + ".orig");
            if (orig.exists()) orig.delete();
        }
    }

    private static List<DocItem> listChildren(ContentResolver cr, Uri treeUri, String parentDocId) {
        List<DocItem> out = new ArrayList<>();
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        try (Cursor c = cr.query(childrenUri, projection, null, null, null)) {
            if (c == null) return out;
            int idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);
            int sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
            while (c.moveToNext()) {
                String id = idIdx >= 0 ? c.getString(idIdx) : null;
                String name = nameIdx >= 0 ? c.getString(nameIdx) : null;
                String mime = mimeIdx >= 0 ? c.getString(mimeIdx) : null;
                long size = (sizeIdx >= 0 && !c.isNull(sizeIdx)) ? c.getLong(sizeIdx) : -1L;
                if (id == null || name == null || name.isEmpty()) continue;
                boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                out.add(new DocItem(id, isDir ? (name + "/") : name, size));
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static String detectGameRootDocId(ContentResolver cr, Uri treeUri, String treeDocId) {
        List<DocItem> rootChildren = listChildren(cr, treeUri, treeDocId);
        for (DocItem item : rootChildren) {
            if (!item.relPath.endsWith("/") && "default.xex".equalsIgnoreCase(item.relPath)) {
                return treeDocId;
            }
        }
        for (DocItem item : rootChildren) {
            if (!item.relPath.endsWith("/")) continue;
            List<DocItem> subChildren = listChildren(cr, treeUri, item.docId);
            for (DocItem sub : subChildren) {
                if (!sub.relPath.endsWith("/") && "default.xex".equalsIgnoreCase(sub.relPath)) {
                    return item.docId;
                }
            }
        }
        return treeDocId;
    }

    private static void collectTreeFiles(ContentResolver cr, Uri treeUri, String docId, String prefix,
                                         List<DocItem> filesOut, AtomicBoolean cancelled) {
        if (cancelled != null && cancelled.get()) return;
        for (DocItem child : listChildren(cr, treeUri, docId)) {
            if (cancelled != null && cancelled.get()) return;
            if (child.relPath.endsWith("/")) {
                String dirName = child.relPath.substring(0, child.relPath.length() - 1);
                String nextPrefix = prefix.isEmpty() ? dirName : (prefix + "/" + dirName);
                collectTreeFiles(cr, treeUri, child.docId, nextPrefix, filesOut, cancelled);
            } else {
                String rel = prefix.isEmpty() ? child.relPath : (prefix + "/" + child.relPath);
                if (isValidRelPath(rel) && !isProtectedRelPath(rel)) {
                    filesOut.add(new DocItem(child.docId, rel, child.size));
                }
            }
        }
    }

    public static ImportResult importFromTreeUri(Context ctx, Uri treeUri, File destDir,
                                             ProgressCallback cb, AtomicBoolean cancelled) {
        if (ctx == null || treeUri == null || destDir == null) {
            return new ImportResult(false, false, 0, 0, 0L, false, "Invalid import destination.");
        }
        ContentResolver cr = ctx.getContentResolver();
        if (cb != null) cb.onStatus("Scanning selected game folder...");
        String startDocId;
        try {
            startDocId = detectGameRootDocId(cr, treeUri, DocumentsContract.getTreeDocumentId(treeUri));
        } catch (Exception e) {
            return new ImportResult(false, false, 0, 0, 0L, false, "Cannot read folder: " + e.getMessage());
        }

        List<DocItem> files = new ArrayList<>();
        collectTreeFiles(cr, treeUri, startDocId, "", files, cancelled);
        if (cancelled != null && cancelled.get()) {
            return new ImportResult(false, true, 0, 0, 0L, false, "Import cancelled.");
        }
        if (files.isEmpty()) {
            return new ImportResult(false, false, 0, 0, 0L, false, "No importable game files found in selected folder.");
        }

        long totalBytes = 0L;
        for (DocItem item : files) {
            if (item.size > 0L) totalBytes += item.size;
        }

        int copied = 0;
        int skipped = 0;
        long bytesDone = 0L;
        byte[] buf = new byte[BUFFER_SIZE];

        try {
            String destCanonical = destDir.getCanonicalPath();
            for (int i = 0; i < files.size(); i++) {
                if (cancelled != null && cancelled.get()) {
                    return new ImportResult(false, true, copied, skipped, bytesDone,
                            new File(destDir, "default.xex").exists(), "Import cancelled.");
                }
                DocItem item = files.get(i);
                File target = new File(destDir, item.relPath);
                if (!target.getCanonicalPath().startsWith(destCanonical + File.separator)) continue;

                if (target.exists() && item.size > 0L && target.length() == item.size) {
                    skipped++;
                    bytesDone += item.size;
                    if (cb != null) cb.onProgress(item.relPath, i + 1, files.size(), bytesDone, totalBytes);
                    continue;
                }

                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                cleanupStaleOrig(target);

                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, item.docId);
                File tmp = new File(parent, target.getName() + ".import_tmp");
                try (InputStream in = cr.openInputStream(docUri);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) continue;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancelled != null && cancelled.get()) {
                            tmp.delete();
                            return new ImportResult(false, true, copied, skipped, bytesDone,
                                    new File(destDir, "default.xex").exists(), "Import cancelled.");
                        }
                        out.write(buf, 0, n);
                        bytesDone += n;
                        if (cb != null) cb.onProgress(item.relPath, i, files.size(), bytesDone, totalBytes);
                    }
                    out.getFD().sync();
                } catch (Exception ex) {
                    tmp.delete();
                    return new ImportResult(false, false, copied, skipped, bytesDone,
                            new File(destDir, "default.xex").exists(),
                            "Failed copying " + item.relPath + ": " + ex.getMessage());
                }

                if (target.exists()) target.delete();
                if (!tmp.renameTo(target)) {
                    return new ImportResult(false, false, copied, skipped, bytesDone,
                            new File(destDir, "default.xex").exists(),
                            "Failed writing " + item.relPath);
                }
                copied++;
                if (cb != null) cb.onProgress(item.relPath, i + 1, files.size(), bytesDone, totalBytes);
            }
        } catch (Exception e) {
            return new ImportResult(false, false, copied, skipped, bytesDone,
                    new File(destDir, "default.xex").exists(), "Import failed: " + e.getMessage());
        }

        boolean hasXex = new File(destDir, "default.xex").exists();
        String msg = String.format(Locale.US, "Imported %d file(s) (%s copied, %d skipped).",
                copied + skipped, formatBytes(bytesDone), skipped);
        return new ImportResult(true, false, copied, skipped, bytesDone, hasXex, msg);
    }

    public static ImportResult importFromZipUri(Context ctx, Uri zipUri, File destDir,
                                            ProgressCallback cb, AtomicBoolean cancelled) {
        if (ctx == null || zipUri == null || destDir == null) {
            return new ImportResult(false, false, 0, 0, 0L, false, "Invalid archive source.");
        }
        ContentResolver cr = ctx.getContentResolver();
        if (cb != null) cb.onStatus("Inspecting archive entries...");

        String stripPrefix = "";
        int totalFiles = 0;
        long totalBytes = 0L;

        try (InputStream raw = cr.openInputStream(zipUri);
             ZipInputStream zis = raw != null ? new ZipInputStream(new BufferedInputStream(raw, BUFFER_SIZE)) : null) {
            if (zis == null) {
                return new ImportResult(false, false, 0, 0, 0L, false, "Cannot open selected archive.");
            }
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (cancelled != null && cancelled.get()) {
                    return new ImportResult(false, true, 0, 0, 0L, false, "Import cancelled.");
                }
                if (entry.isDirectory()) continue;
                String name = normalizeRelPath(entry.getName());
                if (!isValidRelPath(name)) continue;
                if (name.equalsIgnoreCase("default.xex") || name.toLowerCase(Locale.US).endsWith("/default.xex")) {
                    int slash = name.lastIndexOf('/');
                    if (slash >= 0) stripPrefix = name.substring(0, slash + 1);
                }
                totalFiles++;
                if (entry.getSize() > 0L) totalBytes += entry.getSize();
            }
        } catch (Exception e) {
            return new ImportResult(false, false, 0, 0, 0L, false, "Failed reading archive: " + e.getMessage());
        }

        if (totalFiles == 0) {
            return new ImportResult(false, false, 0, 0, 0L, false, "Archive contains no files.");
        }

        int copied = 0;
        int skipped = 0;
        int idx = 0;
        long bytesDone = 0L;
        byte[] buf = new byte[BUFFER_SIZE];

        try (InputStream raw = cr.openInputStream(zipUri);
             ZipInputStream zis = raw != null ? new ZipInputStream(new BufferedInputStream(raw, BUFFER_SIZE)) : null) {
            if (zis == null) {
                return new ImportResult(false, false, 0, 0, 0L, false, "Cannot open archive for extraction.");
            }
            String destCanonical = destDir.getCanonicalPath();
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (cancelled != null && cancelled.get()) {
                    return new ImportResult(false, true, copied, skipped, bytesDone,
                            new File(destDir, "default.xex").exists(), "Import cancelled.");
                }
                if (entry.isDirectory()) continue;
                String rawName = normalizeRelPath(entry.getName());
                if (!stripPrefix.isEmpty() && rawName.startsWith(stripPrefix)) {
                    rawName = rawName.substring(stripPrefix.length());
                }
                idx++;
                if (!isValidRelPath(rawName) || isProtectedRelPath(rawName)) continue;

                File target = new File(destDir, rawName);
                if (!target.getCanonicalPath().startsWith(destCanonical + File.separator)) continue;

                long entrySize = entry.getSize();
                if (target.exists() && entrySize > 0L && target.length() == entrySize) {
                    skipped++;
                    bytesDone += entrySize;
                    if (cb != null) cb.onProgress(rawName, idx, totalFiles, bytesDone, totalBytes);
                    continue;
                }

                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                cleanupStaleOrig(target);

                File tmp = new File(parent, target.getName() + ".import_tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        if (cancelled != null && cancelled.get()) {
                            tmp.delete();
                            return new ImportResult(false, true, copied, skipped, bytesDone,
                                    new File(destDir, "default.xex").exists(), "Import cancelled.");
                        }
                        out.write(buf, 0, n);
                        bytesDone += n;
                        if (cb != null) cb.onProgress(rawName, idx - 1, totalFiles, bytesDone, totalBytes);
                    }
                    out.getFD().sync();
                } catch (Exception ex) {
                    tmp.delete();
                    return new ImportResult(false, false, copied, skipped, bytesDone,
                            new File(destDir, "default.xex").exists(),
                            "Extract error on " + rawName + ": " + ex.getMessage());
                }

                if (target.exists()) target.delete();
                if (!tmp.renameTo(target)) {
                    return new ImportResult(false, false, copied, skipped, bytesDone,
                            new File(destDir, "default.xex").exists(),
                            "Failed writing " + rawName);
                }
                copied++;
                if (cb != null) cb.onProgress(rawName, idx, totalFiles, bytesDone, totalBytes);
            }
        } catch (Exception e) {
            return new ImportResult(false, false, copied, skipped, bytesDone,
                    new File(destDir, "default.xex").exists(), "Archive import failed: " + e.getMessage());
        }

        boolean hasXex = new File(destDir, "default.xex").exists();
        String msg = String.format(Locale.US, "Extracted %d file(s) (%s, %d skipped).",
                copied + skipped, formatBytes(bytesDone), skipped);
        return new ImportResult(true, false, copied, skipped, bytesDone, hasXex, msg);
    }

    public static ImportResult importSingleUris(Context ctx, List<Uri> uris, File destDir,
                                              ProgressCallback cb, AtomicBoolean cancelled) {
        if (ctx == null || uris == null || uris.isEmpty() || destDir == null) {
            return new ImportResult(false, false, 0, 0, 0L, false, "No files selected.");
        }
        ContentResolver cr = ctx.getContentResolver();
        List<String> names = new ArrayList<>();
        List<Long> sizes = new ArrayList<>();
        long totalBytes = 0L;

        for (Uri uri : uris) {
            String name = null;
            long size = -1L;
            try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                    null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int sIdx = c.getColumnIndex(OpenableColumns.SIZE);
                    if (nIdx >= 0) name = c.getString(nIdx);
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx);
                }
            } catch (Exception ignored) {}
            if (name == null || name.isEmpty()) {
                String seg = uri.getLastPathSegment();
                name = (seg != null && !seg.isEmpty()) ? new File(seg).getName() : "imported_file";
            }
            names.add(name);
            sizes.add(size);
            if (size > 0L) totalBytes += size;
        }

        int copied = 0;
        long bytesDone = 0L;
        byte[] buf = new byte[BUFFER_SIZE];

        for (int i = 0; i < uris.size(); i++) {
            if (cancelled != null && cancelled.get()) {
                return new ImportResult(false, true, copied, 0, bytesDone,
                        new File(destDir, "default.xex").exists(), "Import cancelled.");
            }
            String name = new File(names.get(i)).getName();
            File target;
            if ("Coalesced_int.bin".equalsIgnoreCase(name)) {
                target = new File(destDir, "WGame/Localization/Xenon/Coalesced_int.bin");
            } else if ("Xbox360TOC.txt".equalsIgnoreCase(name)) {
                target = new File(destDir, "WGame/Xbox360TOC.txt");
            } else {
                target = new File(destDir, name);
            }
            if (isProtectedRelPath(name)) continue;

            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            cleanupStaleOrig(target);

            File tmp = new File(parent, target.getName() + ".import_tmp");
            try (InputStream in = cr.openInputStream(uris.get(i));
                 FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) continue;
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (cancelled != null && cancelled.get()) {
                        tmp.delete();
                        return new ImportResult(false, true, copied, 0, bytesDone,
                                new File(destDir, "default.xex").exists(), "Import cancelled.");
                    }
                    out.write(buf, 0, n);
                    bytesDone += n;
                    if (cb != null) cb.onProgress(name, i, uris.size(), bytesDone, totalBytes);
                }
                out.getFD().sync();
            } catch (Exception ex) {
                tmp.delete();
                return new ImportResult(false, false, copied, 0, bytesDone,
                        new File(destDir, "default.xex").exists(),
                        "Failed importing " + name + ": " + ex.getMessage());
            }

            if (target.exists()) target.delete();
            if (!tmp.renameTo(target)) {
                return new ImportResult(false, false, copied, 0, bytesDone,
                        new File(destDir, "default.xex").exists(), "Failed saving " + name);
            }
            copied++;
            if (cb != null) cb.onProgress(name, i + 1, uris.size(), bytesDone, totalBytes);
        }

        boolean hasXex = new File(destDir, "default.xex").exists();
        String msg = String.format(Locale.US, "Imported %d file(s) (%s).", copied, formatBytes(bytesDone));
        return new ImportResult(true, false, copied, 0, bytesDone, hasXex, msg);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }
}
