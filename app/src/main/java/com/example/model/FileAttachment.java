package com.example.model;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;
import java.util.Locale;

/**
 * Lightweight metadata record referencing an external document via Storage Access Framework URI.
 * ZERO permanent file bytes are stored inside ZEN app storage.
 * Deleting a row unlinks the reference only and never deletes the user's source document.
 */
@Entity(
        tableName = "file_attachments",
        indices = {
                @Index(value = {"scope_key", "normalized_uri_string"}, unique = true),
                @Index(value = {"folder_id"}),
                @Index(value = {"note_id"}),
                @Index(value = {"link_status"})
        }
)
public class FileAttachment implements Serializable {

    public static final String LINK_STATUS_OK = "OK";
    public static final String LINK_STATUS_NEEDS_RELINK = "NEEDS_RELINK";

    public static final String EXT_PDF = "pdf";
    public static final String EXT_DOC = "doc";
    public static final String EXT_DOCX = "docx";
    public static final String EXT_TXT = "txt";
    public static final String EXT_IMG = "img";
    public static final String EXT_OTHER = "other";

    @PrimaryKey(autoGenerate = true)
    @SerializedName("id")
    private int id;

    @ColumnInfo(name = "note_id")
    @SerializedName("note_id")
    private Integer noteId;

    @ColumnInfo(name = "folder_id")
    @SerializedName("folder_id")
    private Integer folderId;

    @ColumnInfo(name = "uri_string")
    @SerializedName("uri_string")
    private String uriString;

    @ColumnInfo(name = "normalized_uri_string")
    @SerializedName("normalized_uri_string")
    private String normalizedUriString;

    @ColumnInfo(name = "scope_key")
    @SerializedName("scope_key")
    private String scopeKey;

    @ColumnInfo(name = "display_name")
    @SerializedName("display_name")
    private String displayName;

    @ColumnInfo(name = "mime_type")
    @SerializedName("mime_type")
    private String mimeType;

    @ColumnInfo(name = "extension")
    @SerializedName("extension")
    private String extension;

    @ColumnInfo(name = "size_bytes")
    @SerializedName("size_bytes")
    private long sizeBytes;

    @ColumnInfo(name = "subject")
    @SerializedName("subject")
    private String subject;

    @ColumnInfo(name = "category")
    @SerializedName("category")
    private String category;

    @ColumnInfo(name = "topic_tags")
    @SerializedName("topic_tags")
    private String topicTags;

    @ColumnInfo(name = "link_status")
    @SerializedName("link_status")
    private String linkStatus;

    @ColumnInfo(name = "added_at")
    @SerializedName("added_at")
    private long addedAt;

    public FileAttachment(int id, Integer noteId, Integer folderId, String uriString,
                          String normalizedUriString, String scopeKey, String displayName,
                          String mimeType, String extension, long sizeBytes, String subject,
                          String category, String topicTags, String linkStatus, long addedAt) {
        this.id = id;
        this.noteId = noteId;
        this.folderId = folderId;
        this.uriString = uriString != null ? uriString : "";
        this.normalizedUriString = normalizedUriString != null && !normalizedUriString.isEmpty()
                ? normalizedUriString
                : normalizeUriString(this.uriString);
        this.scopeKey = scopeKey != null && !scopeKey.isEmpty()
                ? scopeKey
                : buildScopeKey(noteId, folderId);
        this.displayName = displayName != null && !displayName.trim().isEmpty() ? displayName.trim() : "Attachment";
        this.mimeType = mimeType != null ? mimeType : "application/octet-stream";
        this.extension = extension != null && !extension.isEmpty() ? extension.toLowerCase(Locale.ROOT) : EXT_OTHER;
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.subject = subject != null ? subject.trim() : "";
        this.category = category != null ? category.trim() : "";
        this.topicTags = topicTags != null ? topicTags.trim() : "";
        this.linkStatus = LINK_STATUS_NEEDS_RELINK.equalsIgnoreCase(linkStatus)
                ? LINK_STATUS_NEEDS_RELINK
                : LINK_STATUS_OK;
        this.addedAt = addedAt > 0 ? addedAt : System.currentTimeMillis();
    }

    @Ignore
    public FileAttachment(Integer noteId, Integer folderId, String uriString, String displayName,
                          String mimeType, String extension, long sizeBytes, String subject,
                          String category, String topicTags) {
        this(
                0,
                noteId,
                folderId,
                uriString,
                normalizeUriString(uriString),
                buildScopeKey(noteId, folderId),
                displayName,
                mimeType,
                extension,
                sizeBytes,
                subject,
                category,
                topicTags,
                LINK_STATUS_OK,
                System.currentTimeMillis()
        );
    }

    /**
     * Builds a deterministic uniqueness scope key so duplicate URIs are blocked inside
     * the same note or the same folder (root level uses "root").
     * Linking the same URI inside DIFFERENT notes or folders remains allowed.
     */
    public static String buildScopeKey(Integer noteId, Integer folderId) {
        if (noteId != null && noteId > 0) {
            return "note:" + noteId;
        }
        if (folderId != null && folderId > 0) {
            return "folder:" + folderId;
        }
        return "root";
    }

    /**
     * Normalizes a content URI string by stripping trailing slashes, fragment, and
     * lowercasing scheme/authority while preserving provider-specific document ID casing.
     */
    public static String normalizeUriString(String rawUri) {
        if (rawUri == null) {
            return "";
        }
        String trimmed = rawUri.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        int hashIdx = trimmed.indexOf('#');
        if (hashIdx >= 0) {
            trimmed = trimmed.substring(0, hashIdx);
        }
        while (trimmed.endsWith("/") && trimmed.length() > 8) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        int schemeEnd = trimmed.indexOf("://");
        if (schemeEnd > 0) {
            String scheme = trimmed.substring(0, schemeEnd).toLowerCase(Locale.ROOT);
            int authStart = schemeEnd + 3;
            int pathStart = trimmed.indexOf('/', authStart);
            if (pathStart > authStart) {
                String authority = trimmed.substring(authStart, pathStart).toLowerCase(Locale.ROOT);
                String rest = trimmed.substring(pathStart);
                return scheme + "://" + authority + rest;
            }
            return scheme + "://" + trimmed.substring(authStart).toLowerCase(Locale.ROOT);
        }
        return trimmed;
    }

    public boolean isNeedsRelink() {
        return LINK_STATUS_NEEDS_RELINK.equalsIgnoreCase(linkStatus);
    }

    public boolean isDocFamily() {
        return EXT_DOC.equalsIgnoreCase(extension) || EXT_DOCX.equalsIgnoreCase(extension);
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public Integer getNoteId() {
        return noteId;
    }

    public void setNoteId(Integer noteId) {
        this.noteId = noteId;
        this.scopeKey = buildScopeKey(this.noteId, this.folderId);
    }

    public Integer getFolderId() {
        return folderId;
    }

    public void setFolderId(Integer folderId) {
        this.folderId = folderId;
        this.scopeKey = buildScopeKey(this.noteId, this.folderId);
    }

    public String getUriString() {
        return uriString != null ? uriString : "";
    }

    public void setUriString(String uriString) {
        this.uriString = uriString != null ? uriString : "";
        this.normalizedUriString = normalizeUriString(this.uriString);
    }

    public String getNormalizedUriString() {
        return normalizedUriString != null ? normalizedUriString : "";
    }

    public void setNormalizedUriString(String normalizedUriString) {
        this.normalizedUriString = normalizedUriString != null ? normalizedUriString : "";
    }

    public String getScopeKey() {
        return scopeKey != null ? scopeKey : buildScopeKey(noteId, folderId);
    }

    public void setScopeKey(String scopeKey) {
        this.scopeKey = scopeKey != null ? scopeKey : buildScopeKey(noteId, folderId);
    }

    public String getDisplayName() {
        return displayName != null ? displayName : "Attachment";
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName != null ? displayName.trim() : "Attachment";
    }

    public String getMimeType() {
        return mimeType != null ? mimeType : "application/octet-stream";
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType != null ? mimeType : "application/octet-stream";
    }

    public String getExtension() {
        return extension != null ? extension : EXT_OTHER;
    }

    public void setExtension(String extension) {
        this.extension = extension != null ? extension.toLowerCase(Locale.ROOT) : EXT_OTHER;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = Math.max(0L, sizeBytes);
    }

    public String getSubject() {
        return subject != null ? subject : "";
    }

    public void setSubject(String subject) {
        this.subject = subject != null ? subject.trim() : "";
    }

    public String getCategory() {
        return category != null ? category : "";
    }

    public void setCategory(String category) {
        this.category = category != null ? category.trim() : "";
    }

    public String getTopicTags() {
        return topicTags != null ? topicTags : "";
    }

    public void setTopicTags(String topicTags) {
        this.topicTags = topicTags != null ? topicTags.trim() : "";
    }

    public String getLinkStatus() {
        return linkStatus != null ? linkStatus : LINK_STATUS_OK;
    }

    public void setLinkStatus(String linkStatus) {
        this.linkStatus = LINK_STATUS_NEEDS_RELINK.equalsIgnoreCase(linkStatus)
                ? LINK_STATUS_NEEDS_RELINK
                : LINK_STATUS_OK;
    }

    public long getAddedAt() {
        return addedAt;
    }

    public void setAddedAt(long addedAt) {
        this.addedAt = addedAt;
    }
}
