package com.example.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.model.Note;

import java.util.List;

/**
 * Data Access Object (DAO) for Notes.
 *
 * Defines the database operations (CRUD) for the 'notes' table.
 * Room generates the implementation of these methods at compile time.
 * Methods returning LiveData notify observers whenever the underlying data changes.
 */
@Dao
public interface NoteDao {

    /**
     * Insert a new note into the database. If a note with the same primary key exists, replace it.
     * @param note The Note entity to be saved.
     * @return The row ID of the newly inserted note.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(Note note);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<Note> notes);

    /**
     * Update an existing note in the database matching its primary key.
     * @param note The Note entity with updated values.
     */
    @Update
    void update(Note note);

    /**
     * Delete a note from the database.
     * @param note The Note entity to be removed.
     */
    @Delete
    void delete(Note note);

    /**
     * Delete a note directly by its unique ID.
     * @param id The ID of the note to delete.
     */
    @Query("DELETE FROM notes WHERE id = :id")
    void deleteById(int id);

    /**
     * Retrieve a specific note by ID synchronously (for background threads).
     * @param id The ID of the note.
     * @return The Note object if found, or null.
     */
    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    Note getNoteById(int id);

    /**
     * Fetch all notes ordered by most recently modified first.
     * Returns LiveData so UI automatically updates when notes are added, edited, or deleted.
     */
    @Query("SELECT * FROM notes ORDER BY is_important DESC, timestamp DESC")
    LiveData<List<Note>> getAllNotes();

    @Query("SELECT * FROM notes ORDER BY is_important DESC, timestamp DESC")
    List<Note> getAllNotesSync();

    /**
     * Search notes where the title, content, subject, or category contains the search term.
     * @param query The search keyword.
     * @return LiveData list of matching notes.
     */
    @Query("SELECT * FROM notes WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' OR subject LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' ORDER BY is_important DESC, timestamp DESC")
    LiveData<List<Note>> searchNotes(String query);

    @Query("SELECT * FROM notes WHERE folder_id = :folderId ORDER BY is_important DESC, timestamp DESC")
    LiveData<List<Note>> getNotesByFolder(int folderId);

    @Query("SELECT * FROM notes WHERE folder_id = :folderId ORDER BY is_important DESC, timestamp DESC")
    List<Note> getNotesByFolderSync(int folderId);

    @Query("SELECT * FROM notes WHERE folder_id IS NULL ORDER BY is_important DESC, timestamp DESC")
    LiveData<List<Note>> getRootNotes();

    @Query("SELECT * FROM notes WHERE folder_id IN (:folderIds) ORDER BY is_important DESC, timestamp DESC")
    List<Note> getNotesByFoldersSync(List<Integer> folderIds);

    @Query("DELETE FROM notes WHERE folder_id = :folderId")
    void deleteByFolderId(int folderId);

    @Query("UPDATE notes SET folder_id = :targetFolderId WHERE id = :noteId")
    void moveNoteToFolder(int noteId, Integer targetFolderId);
}
