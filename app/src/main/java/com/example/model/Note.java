package com.example.model;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;

/**
 * Note Entity representing a note item stored in the SQLite database via Room.
 *
 * Supports rich note properties:
 * - Rich text content (HTML / markdown / styled formatting)
 * - Important / Priority / Pinned tag
 * - Color theme / accent highlight
 * - Explicit target date
 * - Hierarchical folder assignment + subject/category metadata for filtering & AI briefs
 */
@Entity(
        tableName = "notes",
        indices = {
                @Index(value = {"folder_id"})
        }
)
public class Note implements Serializable {

    @PrimaryKey(autoGenerate = true)
    @SerializedName("id")
    private int id;

    @ColumnInfo(name = "title")
    @SerializedName("title")
    private String title;

    @ColumnInfo(name = "content")
    @SerializedName("content")
    private String content;

    @ColumnInfo(name = "timestamp")
    @SerializedName("timestamp")
    private long timestamp;

    @ColumnInfo(name = "is_important", defaultValue = "0")
    @SerializedName("isImportant")
    private boolean isImportant;

    @ColumnInfo(name = "color_hex", defaultValue = "")
    @SerializedName("colorHex")
    private String colorHex;

    @ColumnInfo(name = "target_date", defaultValue = "")
    @SerializedName("targetDate")
    private String targetDate;

    @ColumnInfo(name = "folder_id")
    @SerializedName("folder_id")
    private Integer folderId;

    @ColumnInfo(name = "subject", defaultValue = "")
    @SerializedName("subject")
    private String subject;

    @ColumnInfo(name = "category", defaultValue = "")
    @SerializedName("category")
    private String category;

    /**
     * Primary Room constructor.
     */
    public Note(int id, String title, String content, long timestamp, boolean isImportant,
                String colorHex, String targetDate, Integer folderId, String subject, String category) {
        this.id = id;
        this.title = title;
        this.content = content;
        this.timestamp = timestamp;
        this.isImportant = isImportant;
        this.colorHex = colorHex != null ? colorHex : "";
        this.targetDate = targetDate != null ? targetDate : "";
        this.folderId = folderId;
        this.subject = subject != null ? subject.trim() : "";
        this.category = category != null ? category.trim() : "";
    }

    /**
     * Legacy constructor preserving v6 compatibility.
     */
    @Ignore
    public Note(int id, String title, String content, long timestamp, boolean isImportant, String colorHex, String targetDate) {
        this(id, title, content, timestamp, isImportant, colorHex, targetDate, null, "", "");
    }

    /**
     * Legacy/Helper constructor.
     */
    @Ignore
    public Note(int id, String title, String content, long timestamp) {
        this(id, title, content, timestamp, false, "", "", null, "", "");
    }

    /**
     * Convenience constructor for new notes before DB insertion.
     */
    @Ignore
    public Note(String title, String content, long timestamp) {
        this(0, title, content, timestamp, false, "", "", null, "", "");
    }

    @Ignore
    public Note(String title, String content, long timestamp, boolean isImportant, String colorHex, String targetDate) {
        this(0, title, content, timestamp, isImportant, colorHex, targetDate, null, "", "");
    }

    @Ignore
    public Note(String title, String content, long timestamp, boolean isImportant, String colorHex,
                String targetDate, Integer folderId, String subject, String category) {
        this(0, title, content, timestamp, isImportant, colorHex, targetDate, folderId, subject, category);
    }

    // --- Getters and Setters ---

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public boolean isImportant() {
        return isImportant;
    }

    public void setImportant(boolean important) {
        isImportant = important;
    }

    public String getColorHex() {
        return colorHex;
    }

    public void setColorHex(String colorHex) {
        this.colorHex = colorHex;
    }

    public String getTargetDate() {
        return targetDate;
    }

    public void setTargetDate(String targetDate) {
        this.targetDate = targetDate;
    }

    public Integer getFolderId() {
        return folderId;
    }

    public void setFolderId(Integer folderId) {
        this.folderId = folderId;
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
}
