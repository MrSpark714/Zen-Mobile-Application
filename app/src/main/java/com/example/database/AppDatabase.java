package com.example.database;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.example.model.ActivityLog;
import com.example.model.AttendanceHistory;
import com.example.model.ClassSchedule;
import com.example.model.FileAttachment;
import com.example.model.Note;
import com.example.model.NoteFolder;
import com.example.model.Task;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AppDatabase is the central Room database holder for the ZEN application.
 *
 * It uses the Singleton design pattern so only one instance of the SQLite database
 * is opened across the entire application process, saving system resources and
 * preventing concurrency locking issues.
 */
@Database(
        entities = {
                Note.class,
                Task.class,
                ClassSchedule.class,
                AttendanceHistory.class,
                ActivityLog.class,
                NoteFolder.class,
                FileAttachment.class
        },
        version = 7,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    // Database name on device storage
    private static final String DATABASE_NAME = "zen_database.db";

    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE class_schedules ADD COLUMN source TEXT DEFAULT 'MANUAL'");
            database.execSQL("ALTER TABLE class_schedules ADD COLUMN sync_slot_key TEXT DEFAULT ''");
            database.execSQL("ALTER TABLE class_schedules ADD COLUMN synced_version TEXT DEFAULT ''");
        }
    };

    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_folders` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`name` TEXT, " +
                            "`parent_folder_id` INTEGER, " +
                            "`semester_tag` TEXT, " +
                            "`sort_order` INTEGER NOT NULL, " +
                            "`created_at` INTEGER NOT NULL)"
            );
            database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_note_folders_parent_folder_id` ON `note_folders` (`parent_folder_id`)"
            );

            database.execSQL("ALTER TABLE `notes` ADD COLUMN `folder_id` INTEGER");
            database.execSQL("ALTER TABLE `notes` ADD COLUMN `subject` TEXT DEFAULT ''");
            database.execSQL("ALTER TABLE `notes` ADD COLUMN `category` TEXT DEFAULT ''");
            database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_notes_folder_id` ON `notes` (`folder_id`)"
            );

            database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `file_attachments` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`note_id` INTEGER, " +
                            "`folder_id` INTEGER, " +
                            "`uri_string` TEXT, " +
                            "`normalized_uri_string` TEXT, " +
                            "`scope_key` TEXT, " +
                            "`display_name` TEXT, " +
                            "`mime_type` TEXT, " +
                            "`extension` TEXT, " +
                            "`size_bytes` INTEGER NOT NULL, " +
                            "`subject` TEXT, " +
                            "`category` TEXT, " +
                            "`topic_tags` TEXT, " +
                            "`link_status` TEXT, " +
                            "`added_at` INTEGER NOT NULL)"
            );
            database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_file_attachments_scope_key_normalized_uri_string` " +
                            "ON `file_attachments` (`scope_key`, `normalized_uri_string`)"
            );
            database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_file_attachments_folder_id` ON `file_attachments` (`folder_id`)"
            );
            database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_file_attachments_note_id` ON `file_attachments` (`note_id`)"
            );
            database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_file_attachments_link_status` ON `file_attachments` (`link_status`)"
            );
        }
    };

    // Singleton database instance
    private static volatile AppDatabase INSTANCE;

    // Fixed thread pool executor to perform asynchronous database writes (insert, update, delete)
    // off the Android Main (UI) Thread
    private static final int NUMBER_OF_THREADS = 4;
    public static final ExecutorService databaseWriteExecutor =
            Executors.newFixedThreadPool(NUMBER_OF_THREADS);

    /**
     * Abstract method to access the NoteDao. Room implements this automatically.
     */
    public abstract NoteDao noteDao();

    /**
     * Abstract method to access the TaskDao. Room implements this automatically.
     */
    public abstract TaskDao taskDao();

    /**
     * Abstract method to access the ClassScheduleDao.
     */
    public abstract ClassScheduleDao classScheduleDao();

    /**
     * Abstract method to access the AttendanceHistoryDao.
     */
    public abstract AttendanceHistoryDao attendanceHistoryDao();

    /**
     * Abstract method to access the ActivityLogDao.
     */
    public abstract ActivityLogDao activityLogDao();

    /**
     * Abstract method to access the NoteFolderDao.
     */
    public abstract NoteFolderDao noteFolderDao();

    /**
     * Abstract method to access the FileAttachmentDao.
     */
    public abstract FileAttachmentDao fileAttachmentDao();

    /**
     * Thread-safe Singleton getter to retrieve the AppDatabase instance.
     *
     * @param context Application context used to build or open the database.
     * @return The singleton AppDatabase instance.
     */
    public static AppDatabase getInstance(final Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            DATABASE_NAME
                    )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7)
                    // Fallback to destructive migration for legacy pre-v5 schemas
                    .fallbackToDestructiveMigration()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}

