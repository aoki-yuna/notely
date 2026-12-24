package io.github.aokiyuna.notely

import io.github.aokiyuna.notely.data.*
import io.github.aokiyuna.notely.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

private fun millis(zone: ZoneId, dateTime: String): Long =
    ZonedDateTime.of(LocalDateTime.parse(dateTime), zone).toInstant().toEpochMilli()

class ReminderSchedulerTest {
    private val utc: ZoneId = ZoneId.of("UTC")

    @Test
    fun `daily keeps local time across DST`() {
        val newYork = ZoneId.of("America/New_York")
        val trigger = millis(newYork, "2026-03-07T09:00") // EST, spring-forward next day
        val reminder = Reminder(1, trigger, Recurrence.DAILY)
        assertEquals(
            millis(newYork, "2026-03-08T09:00"),
            ReminderScheduler.nextOccurrence(reminder, trigger, newYork),
        )
    }

    @Test
    fun `weekdays skip the weekend and monthly keeps its anchor day`() {
        val friday = millis(utc, "2026-12-25T09:00")
        assertEquals(
            millis(utc, "2026-12-28T09:00"),
            ReminderScheduler.nextOccurrence(Reminder(1, friday, Recurrence.WEEKDAYS), friday, utc),
        )
        val jan31 = Reminder(1, millis(utc, "2026-01-31T09:00"), Recurrence.MONTHLY)
        val february = ReminderScheduler.complete(jan31, jan31.triggerAtMillis, utc)!!
        assertEquals(millis(utc, "2026-02-28T09:00"), february.triggerAtMillis)
        val march = ReminderScheduler.complete(february, february.triggerAtMillis, utc)!!
        assertEquals(millis(utc, "2026-03-31T09:00"), march.triggerAtMillis)
    }

    @Test
    fun `snooze moves fire time but not the recurrence anchor`() {
        val trigger = millis(utc, "2026-12-24T09:00")
        val snoozed = ReminderScheduler.snooze(
            Reminder(1, trigger, Recurrence.DAILY), trigger, minutes = 10,
        )
        assertEquals(trigger + 600_000, snoozed.effectiveAtMillis)
        assertEquals(trigger, snoozed.triggerAtMillis)
        val completed = ReminderScheduler.complete(snoozed, snoozed.effectiveAtMillis, utc)!!
        assertEquals(millis(utc, "2026-12-25T09:00"), completed.triggerAtMillis)
        assertNull(completed.snoozedUntilMillis)
    }

    @Test
    fun `complete skips missed occurrences, early complete advances, one-shot ends`() {
        val trigger = millis(utc, "2026-12-20T09:00")
        val daily = Reminder(1, trigger, Recurrence.DAILY)
        assertEquals(
            millis(utc, "2026-12-24T09:00"),
            ReminderScheduler.complete(daily, millis(utc, "2026-12-23T12:00"), utc)!!.triggerAtMillis,
        )
        val weekly = Reminder(1, millis(utc, "2026-12-27T09:00"), Recurrence.WEEKLY)
        assertEquals(
            millis(utc, "2027-01-03T09:00"),
            ReminderScheduler.complete(weekly, trigger, utc)!!.triggerAtMillis,
        )
        assertNull(ReminderScheduler.complete(Reminder(1, trigger), trigger, utc))
        assertNull(ReminderScheduler.nextOccurrence(Reminder(1, trigger), trigger, utc))
    }

    @Test
    fun `due is ordered and ignores disabled`() {
        val reminders = listOf(
            Reminder(2, 2_000), Reminder(1, 1_000),
            Reminder(3, 500, enabled = false), Reminder(4, 9_000),
        )
        assertEquals(listOf(1L, 2L), ReminderScheduler.due(reminders, 5_000).map { it.noteId })
        assertTrue(ReminderScheduler.isOverdue(Reminder(1, 1_000), 5_000, graceMillis = 3_000))
        assertFalse(ReminderScheduler.isOverdue(Reminder(1, 1_000), 5_000, graceMillis = 5_000))
    }
}

class NoteSearchTest {
    private val notes = listOf(
        Note(id = 1, title = "Kotlin coroutines", body = "structured concurrency", tags = "dev", updatedAt = 0),
        Note(id = 2, title = "Diary", body = "kotlin kotlin kotlin at the café", tags = "life", updatedAt = 0),
        Note(id = 3, title = "Android kotlin", body = "deep work notes", tags = "dev,android", updatedAt = 0),
    )

    @Test
    fun `title match outranks repeated body match, prefix and diacritics match`() {
        val hits = NoteSearch.rank(notes, "kotlin", nowMillis = 0)
        assertEquals(listOf(1L, 3L, 2L), hits.map { it.note.id })
        assertEquals(listOf(1L), NoteSearch.rank(notes, "corout", 0).map { it.note.id })
        assertEquals(listOf(2L), NoteSearch.rank(notes, "cafe", 0).map { it.note.id })
    }

    @Test
    fun `terms are ANDed, phrases verbatim, exclusion and field filters apply`() {
        assertTrue(NoteSearch.rank(notes, "kotlin missing", 0).isEmpty())
        assertEquals(listOf(3L), NoteSearch.rank(notes, "\"deep work\"", 0).map { it.note.id })
        assertTrue(NoteSearch.rank(notes, "\"work deep\"", 0).isEmpty())
        assertEquals(listOf(1L, 2L), NoteSearch.rank(notes, "kotlin -android", 0).map { it.note.id })
        assertEquals(listOf(1L, 3L), NoteSearch.rank(notes, "tag:dev", 0).map { it.note.id }.sorted())
        assertEquals(listOf(2L), NoteSearch.rank(notes, "title:diary", 0).map { it.note.id })
    }

}

class NoteHistoryTest {
    @Test
    fun `deduplicates, caps, and restore keeps pin and folder`() {
        val history = NoteHistory(maxPerNote = 2)
        val v1 = Note(id = 1, title = "A", body = "one")
        assertTrue(history.record(v1, 100) != null)
        assertNull(history.record(v1, 200))
        history.record(v1.copy(body = "two"), 300)
        history.record(v1.copy(body = "three"), 400)
        assertEquals(listOf("three", "two"), history.versions(1).map { it.body })
        val current = v1.copy(body = "current", pinned = true, folderId = 7)
        val restored = history.restore(history.versions(1).last(), current)
        assertEquals("two", restored.body)
        assertTrue(restored.pinned)
        assertEquals(7L, restored.folderId)
    }

    @Test
    fun `line diff and summary`() {
        val lines = NoteDiff.diff("a\nb\nc", "a\nx\nc\nd")
        assertEquals(
            listOf(
                DiffLine(DiffKind.CONTEXT, "a"), DiffLine(DiffKind.REMOVED, "b"),
                DiffLine(DiffKind.ADDED, "x"), DiffLine(DiffKind.CONTEXT, "c"),
                DiffLine(DiffKind.ADDED, "d"),
            ),
            lines,
        )
        val summary = NoteDiff.summarize(lines)
        assertEquals(2, summary.added)
        assertEquals(1, summary.removed)
        assertEquals(0.0, NoteDiff.summarize("same", "same").changedRatio, 0.0)
    }

    @Test
    fun `very large texts use the coarse diff`() {
        val old = (1..600).joinToString("\n") { "line $it" }
        val new = old.replace("line 300", "changed")
        val summary = NoteDiff.summarize(old, new)
        assertEquals(1, summary.added)
        assertEquals(1, summary.removed)
        assertEquals(599, summary.unchanged)
    }
}

private class FakeNoteDao : NoteDao {
    val notes = mutableMapOf<Long, Note>()
    val reminders = mutableMapOf<Long, ReminderEntity>()
    private var nextId = 1L
    override fun observeAll(): Flow<List<Note>> = MutableStateFlow(notes.values.toList())
    override suspend fun getById(id: Long): Note? = notes[id]
    override suspend fun insert(note: Note): Long =
        (if (note.id == 0L) nextId++ else note.id).also { notes[it] = note.copy(id = it) }
    override suspend fun insertAll(notes: List<Note>) { notes.forEach { insert(it) } }
    override suspend fun update(note: Note) { notes[note.id] = note }
    override suspend fun delete(note: Note) { notes.remove(note.id) }
    override fun observeFolders(): Flow<List<Folder>> = MutableStateFlow(emptyList())
    override suspend fun insertFolder(folder: Folder): Long = 1
    override suspend fun deleteFolder(folder: Folder) = Unit
    override suspend fun clearFolder(folderId: Long) = Unit
    private val reminderFlow = MutableStateFlow<List<ReminderEntity>>(emptyList())
    override fun observeReminders(): Flow<List<ReminderEntity>> = reminderFlow
    override suspend fun getReminder(noteId: Long): ReminderEntity? = reminders[noteId]
    override suspend fun upsertReminder(reminder: ReminderEntity) {
        reminders[reminder.noteId] = reminder
        reminderFlow.value = reminders.values.toList()
    }
    override suspend fun deleteReminder(noteId: Long) {
        reminders.remove(noteId)
        reminderFlow.value = reminders.values.toList()
    }
}

class NoteRepositoryFeaturesTest {
    @Test
    fun `edits record history, restore is undoable, reminders persist and reschedule`() = runBlocking {
        val dao = FakeNoteDao()
        val repository = NoteRepository(dao)
        val id = repository.save(Note(title = "Draft", body = "one"))
        repository.save(dao.notes.getValue(id).copy(body = "two"))
        repository.save(dao.notes.getValue(id).copy(body = "two")) // no content change
        assertEquals(listOf("one"), repository.historyFor(id).map { it.body })

        assertTrue(repository.restoreVersion(repository.historyFor(id).single()))
        assertEquals("one", dao.notes.getValue(id).body)
        assertEquals("two", repository.historyFor(id).first().body)

        val trigger = millis(ZoneId.of("UTC"), "2026-12-24T09:00")
        repository.setReminder(Reminder(id, trigger, Recurrence.DAILY))
        assertTrue(repository.snoozeReminder(id, 15, trigger))
        assertEquals(trigger + 900_000, repository.reminders.first().single().effectiveAtMillis)
        assertTrue(repository.completeReminder(id, trigger + 900_000))
        assertEquals(
            trigger + 86_400_000,
            repository.reminders.first().single().triggerAtMillis,
        )
        repository.cancelReminder(id)
        assertFalse(repository.completeReminder(id, trigger))
    }
}
