package io.github.aokiyuna.notely.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class Folder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val body: String = "",
    val folderId: Long? = null,
    /** Comma-separated, normalized lowercase tags. */
    val tags: String = "",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val tagList: List<String>
        get() = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

/** Persisted form of domain.Reminder; recurrence stored by enum name. */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val noteId: Long,
    val triggerAtMillis: Long,
    val recurrence: String,
    val snoozedUntilMillis: Long? = null,
    val enabled: Boolean = true,
    val anchorDayOfMonth: Int? = null,
)
