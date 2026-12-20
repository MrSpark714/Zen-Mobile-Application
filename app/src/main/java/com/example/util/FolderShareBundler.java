package com.example.util;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.example.model.FileAttachment;
import com.example.model.Note;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Streams ZEN notes + healthy SAF-linked files into ONE FLAT ROOT ZIP inside cache/share_bundles/.
 *
 * Guarantees:
 * - Zero nested subdirectories inside the ZIP (WhatsApp-friendly single-folder share).
 * - Zero permanent file duplication (only writes to temporary cache, pruned >24h on startup).
 * - Deterministic collision suffixing (lecture_1.pdf, lecture_1 (2).pdf).
 * - Always writes notes_summary.md and manifest.json at ZIP root, including skipped/unlinked files.
 */
public final class FolderShareBundler {

    public static final String SHARE_BUNDLES_DIR = "share_bundles";
    public static final long STALE_BUNDLE_AGE_MS = 24L * 60L * 60L * 1000L; // 24 hours
    public static final long WARN_MEDIUM_BYTES = 25L * 1024L * 1024L;     // 25 MB
    public static final long WARN_LARGE_BYTES = 100L * 1024L * 1024L;     // 100 MB
    private static final int BUFFER_SIZE = 8192;

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public interface StreamProvider {
        @Nullable
        InputStream openStream(@NonNull FileAttachment attachment) throws IOException;
    }

    public interface ProgressCallback {
        void onProgress(int completedItems, int totalItems, @NonNull String currentFileName);
    }

    public static class PreFlightSummary {
        public final int noteCount;
        public final int readyFileCount;
        public final int unlinkedSkippedCount;
        public final long totalEstimatedBytes;

        public PreFlightSummary(int noteCount, int readyFileCount, int unlinkedSkippedCount, long totalEstimatedBytes) {
            this.noteCount = noteCount;
            this.readyFileCount = readyFileCount;
            this.unlinkedSkippedCount = unlinkedSkippedCount;
            this.totalEstimatedBytes = totalEstimatedBytes;
        }

        public boolean isLargeWarning() {
            return totalEstimatedBytes >= WARN_LARGE_BYTES;
        }

        public boolean isMediumWarning() {
            return totalEstimatedBytes >= WARN_MEDIUM_BYTES && totalEstimatedBytes < WARN_LARGE_BYTES;
        }

        @NonNull
        public String toSubtitleString() {
            String sizeText = AttachmentHelper.formatBytes(totalEstimatedBytes);
            return readyFileCount + (readyFileCount == 1 ? " file ready" : " files ready")
                    + " • " + sizeText + " total"
                    + " (" + unlinkedSkippedCount + " unlinked skipped)";
        }
    }

    public static class BundleResult {
        public final File zipFile;
        public final int bundledFileCount;
        public final List<String> skippedFiles;
        public final long zipSizeBytes;

        public BundleResult(File zipFile, int bundledFileCount, List<String> skippedFiles, long zipSizeBytes) {
            this.zipFile = zipFile;
            this.bundledFileCount = bundledFileCount;
            this.skippedFiles = skippedFiles;
            this.zipSizeBytes = zipSizeBytes;
        }
    }

    private FolderShareBundler() {
    }

    /**
     * Deletes temporary ZIP bundles older than 24 hours. Call from ZenApplication.onCreate().
     */
    public static void cleanupOldBundles(@NonNull Context context) {
        try {
            File dir = new File(context.getCacheDir(), SHARE_BUNDLES_DIR);
            if (!dir.exists() || !dir.isDirectory()) return;
            File[] files = dir.listFiles();
            if (files == null) return;
            long cutoff = System.currentTimeMillis() - STALE_BUNDLE_AGE_MS;
            for (File f : files) {
                if (f.isFile() && f.lastModified() < cutoff) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        } catch (Exception ignored) {
        }
    }

    @NonNull
    public static PreFlightSummary preFlightSummary(
            @Nullable List<Note> notes,
            @Nullable List<FileAttachment> attachments
    ) {
        int noteCount = notes != null ? notes.size() : 0;
        int ready = 0;
        int skipped = 0;
        long bytes = 0L;
        if (attachments != null) {
            for (FileAttachment att : attachments) {
                if (att.isNeedsRelink()) {
                    skipped++;
                } else {
                    ready++;
                    bytes += Math.max(0L, att.getSizeBytes());
                }
            }
        }
        return new PreFlightSummary(noteCount, ready, skipped, bytes);
    }

    /**
     * Creates a flat ZIP bundle inside cache/share_bundles/<slug>_bundle.zip using Android ContentResolver.
     */
    @NonNull
    public static BundleResult buildAndroidZipBundle(
            @NonNull Context context,
            @NonNull String bundleTitle,
            @Nullable String subject,
            @Nullable List<Note> notes,
            @Nullable List<FileAttachment> attachments,
            @Nullable AtomicBoolean cancelled,
            @Nullable ProgressCallback callback
    ) throws IOException {
        File dir = new File(context.getCacheDir(), SHARE_BUNDLES_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create temporary share_bundles directory");
        }

        String slug = AttachmentHelper.slugify(bundleTitle);
        File zipFile = new File(dir, slug + "_bundle.zip");
        if (zipFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            zipFile.delete();
        }

        final ContentResolver resolver = context.getContentResolver();
        StreamProvider provider = att -> {
            if (att.getUriString().isEmpty()) return null;
            return resolver.openInputStream(Uri.parse(att.getUriString()));
        };

        return buildFlatZipToFile(zipFile, bundleTitle, subject, notes, attachments, provider, cancelled, callback);
    }

    /**
     * Pure-Java core flat ZIP builder (testable directly on JVM without Android runtime).
     */
    @NonNull
    public static BundleResult buildFlatZipToFile(
            @NonNull File zipFile,
            @NonNull String bundleTitle,
            @Nullable String subject,
            @Nullable List<Note> notes,
            @Nullable List<FileAttachment> attachments,
            @NonNull StreamProvider streamProvider,
            @Nullable AtomicBoolean cancelled,
            @Nullable ProgressCallback callback
    ) throws IOException {
        List<Note> safeNotes = notes != null ? notes : new ArrayList<>();
        List<FileAttachment> safeAttachments = attachments != null ? attachments : new ArrayList<>();

        Set<String> usedNames = new HashSet<>();
        // Reserve summary & manifest names at ZIP root
        usedNames.add("notes_summary.md");
        usedNames.add("manifest.json");

        List<String> skippedFiles = new ArrayList<>();
        List<Map<String, Object>> manifestEntries = new ArrayList<>();
        List<String> bundledFileNames = new ArrayList<>();
        int totalWork = safeAttachments.size() + 2;
        int completed = 0;
        int bundledCount = 0;
        byte[] buffer = new byte[BUFFER_SIZE];

        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipFile)))) {
            for (FileAttachment att : safeAttachments) {
                if (cancelled != null && cancelled.get()) {
                    throw new IOException("Bundle creation cancelled");
                }
                completed++;
                String displayName = att.getDisplayName();
                if (callback != null) {
                    callback.onProgress(completed, totalWork, displayName);
                }

                if (att.isNeedsRelink()) {
                    skippedFiles.add(displayName + " (needs relink)");
                    manifestEntries.add(buildManifestEntry(att, null, "SKIPPED_NEEDS_RELINK"));
                    continue;
                }

                InputStream in = null;
                try {
                    in = streamProvider.openStream(att);
                    if (in == null) {
                        skippedFiles.add(displayName + " (unreadable)");
                        manifestEntries.add(buildManifestEntry(att, null, "SKIPPED_UNREADABLE"));
                        continue;
                    }
                    String flatName = AttachmentHelper.buildUniqueFlatFileName(displayName, usedNames);
                    ZipEntry entry = new ZipEntry(flatName);
                    zos.putNextEntry(entry);

                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (cancelled != null && cancelled.get()) {
                            zos.closeEntry();
                            throw new IOException("Bundle creation cancelled");
                        }
                        zos.write(buffer, 0, read);
                    }
                    zos.closeEntry();
                    bundledCount++;
                    bundledFileNames.add(flatName);
                    manifestEntries.add(buildManifestEntry(att, flatName, "INCLUDED"));
                } catch (IOException ioEx) {
                    if (cancelled != null && cancelled.get()) {
                        throw ioEx;
                    }
                    skippedFiles.add(displayName + " (access error)");
                    manifestEntries.add(buildManifestEntry(att, null, "SKIPPED_ACCESS_ERROR"));
                } catch (SecurityException secEx) {
                    skippedFiles.add(displayName + " (permission revoked)");
                    manifestEntries.add(buildManifestEntry(att, null, "SKIPPED_PERMISSION_REVOKED"));
                } finally {
                    if (in != null) {
                        try {
                            in.close();
                        } catch (IOException ignored) {
                        }
                    }
                }
            }

            if (cancelled != null && cancelled.get()) {
                throw new IOException("Bundle creation cancelled");
            }

            // 1. Write notes_summary.md at ZIP root
            completed++;
            if (callback != null) {
                callback.onProgress(completed, totalWork, "notes_summary.md");
            }
            String summaryMd = buildNotesSummaryMarkdown(bundleTitle, subject, safeNotes, bundledFileNames, skippedFiles);
            writeZipTextEntry(zos, "notes_summary.md", summaryMd);

            // 2. Write manifest.json at ZIP root
            completed++;
            if (callback != null) {
                callback.onProgress(completed, totalWork, "manifest.json");
            }
            String manifestJson = buildManifestJson(bundleTitle, subject, safeNotes, manifestEntries, skippedFiles);
            writeZipTextEntry(zos, "manifest.json", manifestJson);
        } catch (IOException e) {
            if (zipFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                zipFile.delete();
            }
            throw e;
        }

        return new BundleResult(zipFile, bundledCount, skippedFiles, zipFile.length());
    }

    @NonNull
    public static Uri getShareUri(@NonNull Context context, @NonNull File zipFile) {
        return FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                zipFile
        );
    }

    private static void writeZipTextEntry(@NonNull ZipOutputStream zos, @NonNull String name, @NonNull String content) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zos.putNextEntry(entry);
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    @NonNull
    private static Map<String, Object> buildManifestEntry(
            @NonNull FileAttachment att,
            @Nullable String bundledName,
            @NonNull String status
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("display_name", att.getDisplayName());
        map.put("bundled_file_name", bundledName != null ? bundledName : "");
        map.put("status", status);
        map.put("mime_type", att.getMimeType());
        map.put("extension", att.getExtension());
        map.put("size_bytes", att.getSizeBytes());
        map.put("subject", att.getSubject());
        map.put("category", att.getCategory());
        map.put("topic_tags", att.getTopicTags());
        map.put("original_uri", att.getUriString());
        return map;
    }

    @NonNull
    private static String buildNotesSummaryMarkdown(
            @NonNull String bundleTitle,
            @Nullable String subject,
            @NonNull List<Note> notes,
            @NonNull List<String> bundledFiles,
            @NonNull List<String> skippedFiles
    ) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(bundleTitle).append("\n");
        if (subject != null && !subject.trim().isEmpty()) {
            sb.append("**Subject:** ").append(subject.trim()).append("\n");
        }
        sb.append("**Exported:** ").append(fmt.format(new Date())).append("\n");
        sb.append("**Structure:** Flat single-folder bundle (no nested directories)\n\n");

        sb.append("## Notes (").append(notes.size()).append(")\n\n");
        if (notes.isEmpty()) {
            sb.append("_No notes included in this bundle._\n\n");
        } else {
            for (Note note : notes) {
                String title = (note.getTitle() != null && !note.getTitle().trim().isEmpty())
                        ? note.getTitle().trim()
                        : "Untitled Note";
                sb.append("### ").append(title);
                if (note.isImportant()) {
                    sb.append(" ★");
                }
                sb.append("\n");
                if (!note.getSubject().isEmpty() || !note.getCategory().isEmpty()) {
                    sb.append("_");
                    if (!note.getSubject().isEmpty()) sb.append(note.getSubject());
                    if (!note.getSubject().isEmpty() && !note.getCategory().isEmpty()) sb.append(" • ");
                    if (!note.getCategory().isEmpty()) sb.append(note.getCategory());
                    sb.append("_\n");
                }
                String body = AttachmentHelper.stripHtml(note.getContent());
                if (!body.isEmpty()) {
                    sb.append(body).append("\n");
                }
                sb.append("\n");
            }
        }

        sb.append("## Included Files (").append(bundledFiles.size()).append(")\n\n");
        if (bundledFiles.isEmpty()) {
            sb.append("_No healthy files included._\n\n");
        } else {
            for (String f : bundledFiles) {
                sb.append("- ").append(f).append("\n");
            }
            sb.append("\n");
        }

        if (!skippedFiles.isEmpty()) {
            sb.append("## Skipped / Unlinked Files (").append(skippedFiles.size()).append(")\n\n");
            for (String s : skippedFiles) {
                sb.append("- ").append(s).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    @NonNull
    private static String buildManifestJson(
            @NonNull String bundleTitle,
            @Nullable String subject,
            @NonNull List<Note> notes,
            @NonNull List<Map<String, Object>> attachmentEntries,
            @NonNull List<String> skippedFiles
    ) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("app", "ZEN");
        root.put("format", "flat_single_folder_zip_v1");
        root.put("bundle_title", bundleTitle);
        root.put("subject", subject != null ? subject : "");
        root.put("exported_at", System.currentTimeMillis());

        List<Map<String, Object>> noteSummaries = new ArrayList<>();
        for (Note note : notes) {
            Map<String, Object> nm = new LinkedHashMap<>();
            nm.put("id", note.getId());
            nm.put("title", note.getTitle() != null ? note.getTitle() : "");
            nm.put("subject", note.getSubject());
            nm.put("category", note.getCategory());
            nm.put("is_important", note.isImportant());
            nm.put("target_date", note.getTargetDate() != null ? note.getTargetDate() : "");
            nm.put("updated_at", note.getTimestamp());
            noteSummaries.add(nm);
        }

        root.put("notes", noteSummaries);
        root.put("attachments", attachmentEntries);
        root.put("skipped_files", skippedFiles);
        return GSON.toJson(root);
    }
}
