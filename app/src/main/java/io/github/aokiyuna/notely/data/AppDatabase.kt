package io.github.aokiyuna.notely.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Note::class, Folder::class, ReminderEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "notely.db",
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reminders` (`noteId` INTEGER NOT NULL, " +
                        "`triggerAtMillis` INTEGER NOT NULL, `recurrence` TEXT NOT NULL, " +
                        "`snoozedUntilMillis` INTEGER, `enabled` INTEGER NOT NULL, " +
                        "`anchorDayOfMonth` INTEGER, PRIMARY KEY(`noteId`))",
                )
            }
        }
    }
}
