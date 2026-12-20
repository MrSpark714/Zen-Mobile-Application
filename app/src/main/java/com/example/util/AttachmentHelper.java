package com.example.util;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.Html;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.database.AppDatabase;
import com.example.model.FileAttachment;
import com.example.model.Note;
import com.example.model.NoteFolder;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Storage Access Framework (SAF) utilities for ZEN attachments.
 * - Zero permanent file duplication (persists URIs and lightweight metadata only).
 * - Unlink-only policy (never deletes user files on storage).
 * - Supports safe URI probing, single relink, recursive batch relink via OpenDocumentTree,
 *   deterministic ZIP filename collision suffixing, and AI markdown study brief generation.
 */
public final class AttachmentHelper {

    public static final String[] SUPPORTED_MIME_TYPES = new String[]{
            "application/pdf",
            "text/plain",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "image/*"
    };

    public static class AttachmentMetadata {
        public final String displayName;
        public final String mimeType;
        public final String extension;
        public final long sizeBytes;

        public AttachmentMetadata(String displayName, String mimeType, String extension, long sizeBytes) {
            this.displayName = displayName;
            this.mimeType = mimeType;
            this.extension = extension;
            this.sizeBytes = sizeBytes;
        }
    }

    public static class RelinkResult {
        public final int relinkedCount;
        public final int stillMissingCount;

        public RelinkResult(int relinkedCount, int stillMissingCount) {
            this.relinkedCount = relinkedCount;
            this.stillMissingCount = stillMissingCount;
        }
    }

    public interface OnBrokenLinkCallback {
        void onBrokenLink(FileAttachment attachment);
    }

    private AttachmentHelper() {
    }

    /**
     * Requests persistable READ permission for a SAF URI. Safe against providers that
     * do not support persistable grants (catches SecurityException cleanly).
     */
    public static boolean takePersistableReadPermission(@NonNull Context context, @NonNull Uri uri) {
        try {
            int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
            context.getContentResolver().takePersistableUriPermission(uri, flags);
            return true;
        } catch (SecurityException ignored) {
            return false;
        }
    }

    /**
     * Queries lightweight SAF metadata (display name, MIME type, size) without copying bytes.
     */
    @NonNull
    public static AttachmentMetadata queryMetadata(@NonNull Context context, @NonNull Uri uri) {
        ContentResolver resolver = context.getContentResolver();
        String displayName = null;
        long sizeBytes = 0L;

        try (Cursor cursor = resolver.query(
                uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null,
                null,
                null
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    displayName = cursor.getString(nameIdx);
                }
                int sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = Math.max(0L, cursor.getLong(sizeIdx));
                }
            }
        } catch (Exception ignored) {
        }

        String mimeType = null;
        try {
            mimeType = resolver.getType(uri);
        } catch (Exception ignored) {
        }

        if (displayName == null || displayName.trim().isEmpty()) {
            String lastSegment = uri.getLastPathSegment();
            displayName = (lastSegment != null && !lastSegment.trim().isEmpty())
                    ? lastSegment.trim()
                    : "Attachment";
            int colonIdx = displayName.lastIndexOf(':');
            if (colonIdx >= 0 && colonIdx + 1 < displayName.length()) {
                displayName = displayName.substring(colonIdx + 1);
            }
            int slashIdx = displayName.lastIndexOf('/');
            if (slashIdx >= 0 && slashIdx + 1 < displayName.length()) {
                displayName = displayName.substring(slashIdx + 1);
            }
        }

        if (mimeType == null || mimeType.trim().isEmpty()) {
            mimeType = inferMimeTypeFromName(displayName);
        }

        String extension = classifyExtension(displayName, mimeType);
        return new AttachmentMetadata(displayName.trim(), mimeType, extension, sizeBytes);
    }

    /**
     * Classifies a file into ZEN's filter buckets: pdf, docx, doc, txt, img, or other.
     */
    @NonNull
    public static String classifyExtension(@Nullable String displayName, @Nullable String mimeType) {
        String lowerName = displayName != null ? displayName.trim().toLowerCase(Locale.ROOT) : "";
        String lowerMime = mimeType != null ? mimeType.trim().toLowerCase(Locale.ROOT) : "";

        if (lowerMime.equals("application/pdf") || lowerName.endsWith(".pdf")) {
            return FileAttachment.EXT_PDF;
        }
        if (lowerMime.equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                || lowerName.endsWith(".docx")) {
            return FileAttachment.EXT_DOCX;
        }
        if (lowerMime.equals("application/msword") || lowerName.endsWith(".doc")) {
            return FileAttachment.EXT_DOC;
        }
        if (lowerMime.equals("text/plain")
                || lowerName.endsWith(".txt")
                || lowerName.endsWith(".md")) {
            return FileAttachment.EXT_TXT;
        }
        if (lowerMime.startsWith("image/")
                || lowerName.endsWith(".png")
                || lowerName.endsWith(".jpg")
                || lowerName.endsWith(".jpeg")
                || lowerName.endsWith(".webp")
                || lowerName.endsWith(".gif")
                || lowerName.endsWith(".bmp")) {
            return FileAttachment.EXT_IMG;
        }
        return FileAttachment.EXT_OTHER;
    }

    @NonNull
    public static String inferMimeTypeFromName(@Nullable String displayName) {
        String ext = classifyExtension(displayName, null);
        switch (ext) {
            case FileAttachment.EXT_PDF:
                return "application/pdf";
            case FileAttachment.EXT_DOCX:
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case FileAttachment.EXT_DOC:
                return "application/msword";
            case FileAttachment.EXT_TXT:
                return "text/plain";
            case FileAttachment.EXT_IMG:
                if (displayName != null && displayName.toLowerCase(Locale.ROOT).endsWith(".png")) {
                    return "image/png";
                }
                if (displayName != null && displayName.toLowerCase(Locale.ROOT).endsWith(".webp")) {
                    return "image/webp";
                }
                return "image/jpeg";
            default:
                return "application/octet-stream";
        }
    }

    /**
     * Checks if a persisted SAF URI is currently readable without copying bytes.
     */
    public static boolean isUriAccessible(@NonNull Context context, @Nullable String uriString) {
        if (uriString == null || uriString.trim().isEmpty()) {
            return false;
        }
        try {
            Uri uri = Uri.parse(uriString);
            if (!"content".equalsIgnoreCase(uri.getScheme()) && !"file".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            ContentResolver resolver = context.getContentResolver();
            // First ensure we still have read permission if it's a persisted content URI
            if ("content".equalsIgnoreCase(uri.getScheme())) {
                boolean hasPersistedGrant = false;
                List<UriPermission> perms = resolver.getPersistedUriPermissions();
                if (perms != null) {
                    String targetStr = FileAttachment.normalizeUriString(uriString);
                    for (UriPermission p : perms) {
                        if (p.isReadPermission()) {
                            String permStr = FileAttachment.normalizeUriString(p.getUri().toString());
                            if (permStr.equals(targetStr)) {
                                hasPersistedGrant = true;
                                break;
                            }
                            // Also accept a child document under a granted tree URI
                            try {
                                String treeDocId = DocumentsContract.getTreeDocumentId(p.getUri());
                                if (treeDocId != null && DocumentsContract.isDocumentUri(context, uri)) {
                                    String docId = DocumentsContract.getDocumentId(uri);
                                    if (docId != null && docId.startsWith(treeDocId)) {
                                        hasPersistedGrant = true;
                                        break;
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
                // Fall back to attempting openInputStream directly in case transient permission exists
                if (!hasPersistedGrant) {
                    try (InputStream probe = resolver.openInputStream(uri)) {
                        return probe != null;
                    } catch (SecurityException | FileNotFoundException e) {
                        return false;
                    }
                }
            }

            try (InputStream probe = resolver.openInputStream(uri)) {
                return probe != null;
            }
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Opens a linked attachment using ACTION_VIEW with read grant.
     * If the URI is revoked or missing, marks linkStatus = NEEDS_RELINK and invokes callback.
     */
    public static void openAttachment(
            @NonNull Activity activity,
            @NonNull FileAttachment attachment,
            @Nullable OnBrokenLinkCallback onBrokenLinkCallback
    ) {
        if (attachment.isNeedsRelink()) {
            if (onBrokenLinkCallback != null) {
                onBrokenLinkCallback.onBrokenLink(attachment);
            }
            return;
        }

        Uri uri;
        try {
            uri = Uri.parse(attachment.getUriString());
        } catch (Exception e) {
            markBroken(activity, attachment, onBrokenLinkCallback);
            return;
        }

        // Verify readability before launching external viewer
        AppDatabase.databaseWriteExecutor.execute(() -> {
            boolean readable = isUriAccessible(activity, attachment.getUriString());
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (!readable) {
                    markBroken(activity, attachment, onBrokenLinkCallback);
                    return;
                }
                try {
                    Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                    String mime = !TextUtils.isEmpty(attachment.getMimeType())
                            ? attachment.getMimeType()
                            : inferMimeTypeFromName(attachment.getDisplayName());
                    viewIntent.setDataAndType(uri, mime);
                    viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(Intent.createChooser(viewIntent, "Open " + attachment.getDisplayName()));
                } catch (SecurityException e) {
                    markBroken(activity, attachment, onBrokenLinkCallback);
                } catch (Exception e) {
                    Toast.makeText(activity, "No app found to open this file type.", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private static void markBroken(
            @NonNull Activity activity,
            @NonNull FileAttachment attachment,
            @Nullable OnBrokenLinkCallback onBrokenLinkCallback
    ) {
        attachment.setLinkStatus(FileAttachment.LINK_STATUS_NEEDS_RELINK);
        AppDatabase.databaseWriteExecutor.execute(() ->
                AppDatabase.getInstance(activity).fileAttachmentDao()
                        .updateLinkStatus(attachment.getId(), FileAttachment.LINK_STATUS_NEEDS_RELINK)
        );
        if (onBrokenLinkCallback != null) {
            onBrokenLinkCallback.onBrokenLink(attachment);
        } else {
            Toast.makeText(activity, "File unlinked. Tap to relink.", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Scans a user-selected SAF directory tree (recursively via DocumentsContract, no extra library)
     * and relinks NEEDS_RELINK attachments matching by exact displayName + sizeBytes (fallback displayName).
     */
    @NonNull
    public static RelinkResult batchRelinkFromTree(
            @NonNull Context context,
            @NonNull Uri treeUri,
            @NonNull List<FileAttachment> unlinkedList
    ) {
        if (unlinkedList.isEmpty()) {
            return new RelinkResult(0, 0);
        }

        takePersistableReadPermission(context, treeUri);

        // Index unlinked files by lowercase display name
        Map<String, List<FileAttachment>> missingByName = new HashMap<>();
        for (FileAttachment att : unlinkedList) {
            String key = att.getDisplayName().trim().toLowerCase(Locale.ROOT);
            List<FileAttachment> bucket = missingByName.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                missingByName.put(key, bucket);
            }
            bucket.add(att);
        }

        ContentResolver resolver = context.getContentResolver();
        String rootDocId;
        try {
            rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
        } catch (Exception e) {
            return new RelinkResult(0, unlinkedList.size());
        }

        Deque<String> dirQueue = new ArrayDeque<>();
        dirQueue.add(rootDocId);
        int relinked = 0;
        int visitedDirs = 0;
        final int MAX_DIRS = 250; // Guard against gigantic recursive trees

        AppDatabase db = AppDatabase.getInstance(context);

        while (!dirQueue.isEmpty() && !missingByName.isEmpty() && visitedDirs < MAX_DIRS) {
            String currentDirId = dirQueue.poll();
            visitedDirs++;
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDirId);

            try (Cursor cursor = resolver.query(
                    childrenUri,
                    new String[]{
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                            DocumentsContract.Document.COLUMN_SIZE
                    },
                    null,
                    null,
                    null
            )) {
                if (cursor == null) continue;
                while (cursor.moveToNext() && !missingByName.isEmpty()) {
                    String docId = cursor.getString(0);
                    String name = cursor.getString(1);
                    String mime = cursor.getString(2);
                    long size = cursor.isNull(3) ? 0L : Math.max(0L, cursor.getLong(3));

                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                        dirQueue.add(docId);
                        continue;
                    }
                    if (name == null || name.trim().isEmpty()) continue;

                    String key = name.trim().toLowerCase(Locale.ROOT);
                    List<FileAttachment> candidates = missingByName.get(key);
                    if (candidates == null || candidates.isEmpty()) continue;

                    // Prefer exact name + size match; otherwise match first by name
                    FileAttachment matched = null;
                    for (FileAttachment candidate : candidates) {
                        if (candidate.getSizeBytes() > 0 && size > 0 && candidate.getSizeBytes() == size) {
                            matched = candidate;
                            break;
                        }
                    }
                    if (matched == null) {
                        matched = candidates.get(0);
                    }

                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    String uriStr = docUri.toString();
                    String normalized = FileAttachment.normalizeUriString(uriStr);
                    String finalMime = (mime != null && !mime.isEmpty()) ? mime : inferMimeTypeFromName(name);
                    long finalSize = size > 0 ? size : matched.getSizeBytes();

                    db.fileAttachmentDao().relinkAttachment(matched.getId(), uriStr, normalized, finalSize, finalMime);
                    relinked++;

                    candidates.remove(matched);
                    if (candidates.isEmpty()) {
                        missingByName.remove(key);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        int stillMissing = Math.max(0, unlinkedList.size() - relinked);
        return new RelinkResult(relinked, stillMissing);
    }

    /**
     * Generates a deterministic flat filename inside a ZIP root, adding " (2)", " (3)"...
     * before the extension on collision (e.g., lecture_1.pdf -> lecture_1 (2).pdf).
     */
    @NonNull
    public static String buildUniqueFlatFileName(@Nullable String rawName, @NonNull Set<String> usedLowerNames) {
        String sanitized = sanitizeFileName(rawName);
        if (sanitized.isEmpty()) {
            sanitized = "attachment";
        }
        String lower = sanitized.toLowerCase(Locale.ROOT);
        if (!usedLowerNames.contains(lower)) {
            usedLowerNames.add(lower);
            return sanitized;
        }

        int dotIndex = sanitized.lastIndexOf('.');
        String baseName = (dotIndex > 0) ? sanitized.substring(0, dotIndex) : sanitized;
        String extPart = (dotIndex > 0) ? sanitized.substring(dotIndex) : "";

        int counter = 2;
        while (counter < 10_000) {
            String candidate = baseName + " (" + counter + ")" + extPart;
            String candidateLower = candidate.toLowerCase(Locale.ROOT);
            if (!usedLowerNames.contains(candidateLower)) {
                usedLowerNames.add(candidateLower);
                return candidate;
            }
            counter++;
        }
        String fallback = baseName + "_" + System.currentTimeMillis() + extPart;
        usedLowerNames.add(fallback.toLowerCase(Locale.ROOT));
        return fallback;
    }

    @NonNull
    public static String sanitizeFileName(@Nullable String rawName) {
        if (rawName == null) return "";
        String stripped = rawName.replace('\\', '_').replace('/', '_').trim();
        stripped = stripped.replaceAll("[:*?\"<>|]", "_");
        while (stripped.startsWith(".")) {
            stripped = stripped.substring(1);
        }
        return stripped.trim();
    }

    @NonNull
    public static String slugify(@Nullable String text) {
        if (text == null || text.trim().isEmpty()) {
            return "zen_notes";
        }
        String slug = text.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) return "zen_notes";
        return slug.length() > 40 ? slug.substring(0, 40) : slug;
    }

    @NonNull
    public static String formatBytes(long bytes) {
        if (bytes <= 0L) return "0 KB";
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.getDefault(), "%.0f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format(Locale.getDefault(), mb >= 10.0 ? "%.0f MB" : "%.1f MB", mb);
        }
        double gb = mb / 1024.0;
        return String.format(Locale.getDefault(), "%.2f GB", gb);
    }

    @NonNull
    public static String stripHtml(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return "";
        if (!raw.contains("<") || !raw.contains(">")) {
            return raw.trim();
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                return Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString().trim();
            } else {
                return Html.fromHtml(raw).toString().trim();
            }
        } catch (Throwable ignored) {
            // Safe fallback for pure JVM tests where Android Html stub returns null/throws
            return raw.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        }
    }

    /**
     * Generates a compact, LLM-ready Markdown study brief summarizing a folder or selected notes
     * along with all linked attachments (including unlinked/skipped status).
     */
    @NonNull
    public static String buildStudyBriefMarkdown(
            @Nullable NoteFolder folder,
            @Nullable String customTitle,
            @Nullable List<Note> notes,
            @Nullable List<FileAttachment> attachments
    ) {
        String title = (customTitle != null && !customTitle.trim().isEmpty())
                ? customTitle.trim()
                : (folder != null ? folder.getDisplayLabel() : "ZEN Study Brief");
        SimpleDateFormat fmt = new SimpleDateFormat("MMM d, yyyy", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(title).append("\n");
        sb.append("Exported from ZEN • ").append(fmt.format(new Date())).append("\n\n");

        int noteCount = notes != null ? notes.size() : 0;
        int attCount = attachments != null ? attachments.size() : 0;
        sb.append("Summary: ").append(noteCount).append(noteCount == 1 ? " note" : " notes")
                .append(" • ").append(attCount).append(attCount == 1 ? " attachment" : " attachments")
                .append("\n\n");

        if (notes != null && !notes.isEmpty()) {
            sb.append("## Notes\n\n");
            for (Note note : notes) {
                String nTitle = (note.getTitle() != null && !note.getTitle().trim().isEmpty())
                        ? note.getTitle().trim()
                        : "Untitled Note";
                sb.append("### ").append(nTitle);
                if (note.isImportant()) {
                    sb.append(" [PINNED]");
                }
                sb.append("\n");

                List<String> meta = new ArrayList<>();
                if (!note.getSubject().isEmpty()) meta.add("Subject: " + note.getSubject());
                if (!note.getCategory().isEmpty()) meta.add("Category: " + note.getCategory());
                if (note.getTargetDate() != null && !note.getTargetDate().isEmpty()) {
                    meta.add("Date: " + note.getTargetDate());
                }
                if (!meta.isEmpty()) {
                    sb.append("_").append(joinWith(" • ", meta)).append("_\n");
                }

                String body = stripHtml(note.getContent());
                if (!body.isEmpty()) {
                    sb.append(body).append("\n");
                }
                sb.append("\n");
            }
        }

        if (attachments != null && !attachments.isEmpty()) {
            sb.append("## Reference Files\n\n");
            for (FileAttachment att : attachments) {
                sb.append("- **").append(att.getDisplayName()).append("** (")
                        .append(att.getExtension().toUpperCase(Locale.ROOT))
                        .append(", ").append(formatBytes(att.getSizeBytes())).append(")");
                if (!att.getCategory().isEmpty()) {
                    sb.append(" • ").append(att.getCategory());
                }
                if (!att.getTopicTags().isEmpty()) {
                    sb.append(" • ").append(att.getTopicTags());
                }
                if (att.isNeedsRelink()) {
                    sb.append(" [UNLINKED / NEEDS RELINK]");
                }
                sb.append("\n");
            }
            sb.append("\n");
        }

        sb.append("---\n");
        sb.append("Prompt tip: Ask your AI assistant to summarize key concepts, generate practice MCQs, or map attached lecture topics into a revision checklist.\n");
        return sb.toString();
    }

    @NonNull
    private static String joinWith(@NonNull String delimiter, @NonNull List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(delimiter);
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    /**
     * Copies study brief markdown to clipboard and opens a chooser for AI / sharing apps.
     */
    public static void copyStudyBriefAndOpenAi(@NonNull Context context, @NonNull String briefMarkdown, @NonNull String subjectTitle) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("ZEN Study Brief", briefMarkdown));
        }
        Toast.makeText(context, "Study brief copied to clipboard", Toast.LENGTH_SHORT).show();

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, subjectTitle);
        sendIntent.putExtra(Intent.EXTRA_TEXT, briefMarkdown);
        sendIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(Intent.createChooser(sendIntent, "Open Study Brief in AI / App"));
        } catch (Exception ignored) {
        }
    }
}
