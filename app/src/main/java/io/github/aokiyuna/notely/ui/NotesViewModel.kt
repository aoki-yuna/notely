package io.github.aokiyuna.notely.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.aokiyuna.notely.data.Folder
import io.github.aokiyuna.notely.data.Note
import io.github.aokiyuna.notely.data.NoteRepository
import io.github.aokiyuna.notely.domain.ExportImport
import io.github.aokiyuna.notely.domain.NoteFilter
import io.github.aokiyuna.notely.domain.NoteListMode
import io.github.aokiyuna.notely.domain.NoteVersion
import io.github.aokiyuna.notely.domain.Recurrence
import io.github.aokiyuna.notely.domain.Reminder
import io.github.aokiyuna.notely.domain.ReminderScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val tags: List<String> = emptyList(),
    val query: String = "",
    val selectedFolderId: Long? = null,
    val selectedTag: String? = null,
    val mode: NoteListMode = NoteListMode.ACTIVE,
    val message: String? = null,
    val reminders: List<Reminder> = emptyList(),
) {
    /** Reminders whose fire time has passed, soonest first. */
    fun dueReminders(nowMillis: Long): List<Reminder> = ReminderScheduler.due(reminders, nowMillis)
}

class NotesViewModel(private val repository: NoteRepository) : ViewModel() {

    private val query = MutableStateFlow("")
    private val folderId = MutableStateFlow<Long?>(null)
    private val tag = MutableStateFlow<String?>(null)
    private val mode = MutableStateFlow(NoteListMode.ACTIVE)
    private val message = MutableStateFlow<String?>(null)

    private data class Filters(
        val query: String,
        val folderId: Long?,
        val tag: String?,
        val mode: NoteListMode,
    )

    private val filters = combine(query, folderId, tag, mode) { q, f, t, m ->
        Filters(q, f, t, m)
    }

    val uiState: StateFlow<NotesUiState> = combine(
        repository.notes,
        repository.folders,
        repository.reminders,
        filters,
        message,
    ) { notes, folders, reminders, filters, msg ->
        NotesUiState(
            notes = NoteFilter.apply(
                notes, filters.query, filters.folderId, filters.tag, filters.mode,
            ),
            folders = folders,
            tags = NoteFilter.allTags(notes),
            query = filters.query,
            selectedFolderId = filters.folderId,
            selectedTag = filters.tag,
            mode = filters.mode,
            message = msg,
            reminders = reminders,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotesUiState())

    fun setQuery(value: String) = query.update { value }
    fun selectFolder(id: Long?) = folderId.update { id }
    fun selectTag(value: String?) = tag.update { value }
    fun setMode(value: NoteListMode) = mode.update { value }
    fun consumeMessage() = message.update { null }

    fun togglePin(note: Note) = viewModelScope.launch {
        repository.setPinned(note, !note.pinned)
    }

    fun toggleArchive(note: Note) = viewModelScope.launch {
        repository.setArchived(note, !note.archived)
        message.update { if (note.archived) "Note restored" else "Note archived" }
    }

    fun delete(note: Note) = viewModelScope.launch {
        repository.delete(note)
        message.update { "Note deleted" }
    }

    fun createFolder(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) repository.createFolder(name)
    }

    fun deleteFolder(folder: Folder) = viewModelScope.launch {
        repository.deleteFolder(folder)
        if (folderId.value == folder.id) folderId.update { null }
    }

    suspend fun loadNote(id: Long): Note? = repository.getNote(id)

    fun setReminder(noteId: Long, triggerAtMillis: Long, recurrence: Recurrence) =
        viewModelScope.launch {
            repository.setReminder(Reminder(noteId, triggerAtMillis, recurrence))
            message.update { "Reminder set" }
        }

    fun snoozeReminder(noteId: Long, minutes: Int = 10) = viewModelScope.launch {
        if (repository.snoozeReminder(noteId, minutes, System.currentTimeMillis())) {
            message.update { "Snoozed for $minutes min" }
        }
    }

    fun completeReminder(noteId: Long) = viewModelScope.launch {
        repository.completeReminder(noteId, System.currentTimeMillis())
    }

    fun cancelReminder(noteId: Long) = viewModelScope.launch {
        repository.cancelReminder(noteId)
    }

    fun historyFor(noteId: Long): List<NoteVersion> = repository.historyFor(noteId)

    fun restoreVersion(version: NoteVersion) = viewModelScope.launch {
        if (repository.restoreVersion(version)) message.update { "Version restored" }
    }

    suspend fun save(note: Note): Long = repository.save(
        note.copy(tags = NoteFilter.normalizeTags(note.tags)),
    )

    suspend fun exportJson(): String {
        val state = uiState.value
        // Export the full library, not the current filter.
        val all = repository.notes.first()
        return ExportImport.export(all, state.folders)
    }

    fun importJson(json: String) = viewModelScope.launch {
        runCatching {
            val result = ExportImport.parse(json)
            result.folders.forEach { repository.createFolder(it.name) }
            repository.importNotes(result.notes.map { it.copy(id = 0) })
            message.update { "Imported ${result.notes.size} notes" }
        }.onFailure { error ->
            message.update { "Import failed: ${error.message}" }
        }
    }

    companion object {
        fun factory(repository: NoteRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    NotesViewModel(repository) as T
            }
    }
}
