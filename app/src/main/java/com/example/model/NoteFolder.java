package com.example.model;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;

/**
 * Hierarchical folder entity for organizing ZEN notes and SAF-linked reference files.
 * Supports root folders (parentFolderId == null) and subfolders.
 */
@Entity(
        tableName = "note_folders",
        indices = {
                @Index(value = {"parent_folder_id"})
        }
)
public class NoteFolder implements Serializable {

    @PrimaryKey(autoGenerate = true)
    @SerializedName("id")
    private int id;

    @ColumnInfo(name = "name")
    @SerializedName("name")
    private String name;

    @ColumnInfo(name = "parent_folder_id")
    @SerializedName("parent_folder_id")
    private Integer parentFolderId;

    @ColumnInfo(name = "semester_tag")
    @SerializedName("semester_tag")
    private String semesterTag;

    @ColumnInfo(name = "sort_order")
    @SerializedName("sort_order")
    private int sortOrder;

    @ColumnInfo(name = "created_at")
    @SerializedName("created_at")
    private long createdAt;

    public NoteFolder(int id, String name, Integer parentFolderId, String semesterTag, int sortOrder, long createdAt) {
        this.id = id;
        this.name = name != null ? name.trim() : "";
        this.parentFolderId = parentFolderId;
        this.semesterTag = semesterTag != null ? semesterTag.trim() : "";
        this.sortOrder = sortOrder;
        this.createdAt = createdAt;
    }

    @Ignore
    public NoteFolder(String name, Integer parentFolderId, String semesterTag) {
        this(0, name, parentFolderId, semesterTag, 0, System.currentTimeMillis());
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getName() {
        return name != null ? name : "";
    }

    public void setName(String name) {
        this.name = name != null ? name.trim() : "";
    }

    public Integer getParentFolderId() {
        return parentFolderId;
    }

    public void setParentFolderId(Integer parentFolderId) {
        this.parentFolderId = parentFolderId;
    }

    public String getSemesterTag() {
        return semesterTag != null ? semesterTag : "";
    }

    public void setSemesterTag(String semesterTag) {
        this.semesterTag = semesterTag != null ? semesterTag.trim() : "";
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public String getDisplayLabel() {
        if (!getSemesterTag().isEmpty()) {
            return getName() + " (" + getSemesterTag() + ")";
        }
        return getName();
    }
}
