package com.example.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.model.NoteFolder;

import java.util.List;

/**
 * DAO for hierarchical NoteFolder records.
 * Deleting a folder removes only ZEN Room rows — never user files on disk.
 */
@Dao
public interface NoteFolderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(NoteFolder folder);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<NoteFolder> folders);

    @Update
    void update(NoteFolder folder);

    @Delete
    void delete(NoteFolder folder);

    @Query("DELETE FROM note_folders WHERE id = :id")
    void deleteById(int id);

    @Query("SELECT * FROM note_folders WHERE id = :id LIMIT 1")
    NoteFolder getFolderById(int id);

    @Query("SELECT * FROM note_folders WHERE id = :id LIMIT 1")
    LiveData<NoteFolder> observeFolderById(int id);

    @Query("SELECT * FROM note_folders WHERE parent_folder_id IS NULL ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    LiveData<List<NoteFolder>> getRootFolders();

    @Query("SELECT * FROM note_folders WHERE parent_folder_id = :parentId ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    LiveData<List<NoteFolder>> getSubfolders(int parentId);

    @Query("SELECT * FROM note_folders WHERE parent_folder_id = :parentId ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    List<NoteFolder> getSubfoldersSync(int parentId);

    @Query("SELECT * FROM note_folders ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    LiveData<List<NoteFolder>> getAllFolders();

    @Query("SELECT * FROM note_folders ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    List<NoteFolder> getAllFoldersSync();

    @Query("SELECT * FROM note_folders WHERE name LIKE '%' || :query || '%' OR semester_tag LIKE '%' || :query || '%' ORDER BY name COLLATE NOCASE ASC")
    LiveData<List<NoteFolder>> searchFolders(String query);
}
