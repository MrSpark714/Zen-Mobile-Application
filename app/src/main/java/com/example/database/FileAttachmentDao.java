package com.example.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.model.FileAttachment;

import java.util.List;

/**
 * DAO for FileAttachment metadata references.
 * All deletes are strictly unlink-only (Room row removal, zero source-file deletion).
 */
@Dao
public interface FileAttachmentDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    long insert(FileAttachment attachment);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAllIgnoreDuplicates(List<FileAttachment> attachments);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<FileAttachment> attachments);

    @Update
    void update(FileAttachment attachment);

    @Delete
    void delete(FileAttachment attachment);

    @Query("DELETE FROM file_attachments WHERE id = :id")
    void deleteById(int id);

    @Query("DELETE FROM file_attachments WHERE note_id = :noteId")
    void deleteByNoteId(int noteId);

    @Query("DELETE FROM file_attachments WHERE folder_id = :folderId")
    void deleteByFolderId(int folderId);

    @Query("SELECT * FROM file_attachments WHERE id = :id LIMIT 1")
    FileAttachment getById(int id);

    @Query("SELECT COUNT(*) FROM file_attachments WHERE scope_key = :scopeKey AND normalized_uri_string = :normalizedUri")
    int countByScopeAndUri(String scopeKey, String normalizedUri);

    @Query("SELECT * FROM file_attachments ORDER BY added_at DESC")
    LiveData<List<FileAttachment>> getAllAttachments();

    @Query("SELECT * FROM file_attachments ORDER BY added_at DESC")
    List<FileAttachment> getAllAttachmentsSync();

    @Query("SELECT * FROM file_attachments WHERE folder_id = :folderId ORDER BY added_at DESC")
    LiveData<List<FileAttachment>> getAttachmentsByFolder(int folderId);

    @Query("SELECT * FROM file_attachments WHERE folder_id = :folderId ORDER BY added_at DESC")
    List<FileAttachment> getAttachmentsByFolderSync(int folderId);

    @Query("SELECT * FROM file_attachments WHERE note_id = :noteId ORDER BY added_at DESC")
    LiveData<List<FileAttachment>> getAttachmentsByNote(int noteId);

    @Query("SELECT * FROM file_attachments WHERE note_id = :noteId ORDER BY added_at DESC")
    List<FileAttachment> getAttachmentsByNoteSync(int noteId);

    @Query("SELECT * FROM file_attachments WHERE folder_id IS NULL AND note_id IS NULL ORDER BY added_at DESC")
    LiveData<List<FileAttachment>> getRootAttachments();

    @Query("SELECT * FROM file_attachments WHERE link_status = 'NEEDS_RELINK' ORDER BY added_at DESC")
    LiveData<List<FileAttachment>> getUnlinkedAttachments();

    @Query("SELECT * FROM file_attachments WHERE link_status = 'NEEDS_RELINK' ORDER BY added_at DESC")
    List<FileAttachment> getUnlinkedAttachmentsSync();

    @Query("SELECT COUNT(*) FROM file_attachments WHERE link_status = 'NEEDS_RELINK'")
    LiveData<Integer> observeUnlinkedCount();

    @Query("SELECT COUNT(*) FROM file_attachments WHERE link_status = 'NEEDS_RELINK' AND folder_id = :folderId")
    LiveData<Integer> observeUnlinkedCountForFolder(int folderId);

    @Query("UPDATE file_attachments SET link_status = :status WHERE id = :id")
    void updateLinkStatus(int id, String status);

    @Query("UPDATE file_attachments SET uri_string = :uriString, normalized_uri_string = :normalizedUri, size_bytes = :sizeBytes, mime_type = :mimeType, link_status = 'OK' WHERE id = :id")
    void relinkAttachment(int id, String uriString, String normalizedUri, long sizeBytes, String mimeType);

    @Query("SELECT * FROM file_attachments WHERE " +
            "(display_name LIKE '%' || :query || '%' OR subject LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' OR topic_tags LIKE '%' || :query || '%') " +
            "ORDER BY added_at DESC")
    LiveData<List<FileAttachment>> searchAttachments(String query);

    @Query("SELECT * FROM file_attachments WHERE note_id IN (:noteIds) ORDER BY added_at DESC")
    List<FileAttachment> getAttachmentsForNotesSync(List<Integer> noteIds);

    @Query("SELECT * FROM file_attachments WHERE folder_id IN (:folderIds) ORDER BY added_at DESC")
    List<FileAttachment> getAttachmentsForFoldersSync(List<Integer> folderIds);
}
