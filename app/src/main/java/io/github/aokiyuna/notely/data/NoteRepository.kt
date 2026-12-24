package io.github.aokiyuna.notely.data

import io.github.aokiyuna.notely.domain.NoteHistory
import io.github.aokiyuna.notely.domain.NoteVersion
import io.github.aokiyuna.notely.domain.Recurrence
import io.github.aokiyuna.notely.domain.Reminder
import io.github.aokiyuna.notely.domain.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Single source of truth for notes and folders. UI never touches Room directly. */
class NoteRepository(private val dao: NoteDao, private val history: NoteHistory = NoteHistory()) {

    val notes: Flow<List<Note>> = dao.observeAll()
    val folders: Flow<List<Folder>> = dao.observeFolders()
    val reminders: Flow<List<Reminder>> = dao.observeReminders().map { rows -> rows.map { it.toDomain() } }

    suspend fun getNote(id: Long): Note? = dao.getById(id)

    /**
     * Inserts or updates; returns the persisted id. Blank notes are still
     * saved as drafts. Previous content is recorded in history before an
     * edit, so any edit (including a restore) can be undone.
     */
    suspend fun save(note: Note): Long {
        val now = System.currentTimeMillis()
        return if (note.id == 0L) {
            dao.insert(note.copy(createdAt = now, updatedAt = now))
        } else {
            dao.getById(note.id)
                ?.takeIf { it.title != note.title || it.body != note.body || it.tags != note.tags }
                ?.let { history.record(it, now) }
            dao.update(note.copy(updatedAt = now))
            note.id
        }
    }

    suspend fun setPinned(note: Note, pinned: Boolean) =
        dao.update(note.copy(pinned = pinned))

    suspend fun setArchived(note: Note, archived: Boolean) =
        dao.update(note.copy(archived = archived, pinned = if (archived) false else note.pinned))

    fun historyFor(noteId: Long): List<NoteVersion> = history.versions(noteId)

    /** Restores [version]; replaced content lands in history via [save]. */
    suspend fun restoreVersion(version: NoteVersion): Boolean {
        val current = dao.getById(version.noteId) ?: return false
        save(history.restore(version, current))
        return true
    }

    suspend fun delete(note: Note) {
        dao.deleteReminder(note.id)
        history.clear(note.id)
        dao.delete(note)
    }

    suspend fun createFolder(name: String): Long =
        dao.insertFolder(Folder(name = name.trim()))

    suspend fun deleteFolder(folder: Folder) {
        dao.clearFolder(folder.id)
        dao.deleteFolder(folder)
    }

    suspend fun importNotes(notes: List<Note>) = dao.insertAll(notes)

    suspend fun setReminder(reminder: Reminder) = dao.upsertReminder(reminder.toEntity())

    suspend fun cancelReminder(noteId: Long) = dao.deleteReminder(noteId)

    /** Snoozes the note's reminder; false when the note has none. */
    suspend fun snoozeReminder(noteId: Long, minutes: Int, nowMillis: Long): Boolean {
        val reminder = dao.getReminder(noteId)?.toDomain() ?: return false
        dao.upsertReminder(ReminderScheduler.snooze(reminder, nowMillis, minutes).toEntity())
        return true
    }

    /** Recurring reminders reschedule to their next occurrence; one-shot are removed. */
    suspend fun completeReminder(noteId: Long, nowMillis: Long): Boolean {
        val reminder = dao.getReminder(noteId)?.toDomain() ?: return false
        val next = ReminderScheduler.complete(reminder, nowMillis)
        if (next == null) dao.deleteReminder(noteId) else dao.upsertReminder(next.toEntity())
        return true
    }

    private fun ReminderEntity.toDomain() = Reminder(
        noteId, triggerAtMillis,
        // Unknown names (future format) degrade to a one-shot reminder.
        Recurrence.entries.firstOrNull { it.name == recurrence } ?: Recurrence.NONE,
        snoozedUntilMillis, enabled, anchorDayOfMonth,
    )

    private fun Reminder.toEntity() = ReminderEntity(
        noteId, triggerAtMillis, recurrence.name, snoozedUntilMillis, enabled, anchorDayOfMonth,
    )
}
