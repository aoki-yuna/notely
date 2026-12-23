package io.github.aokiyuna.notely.data

import kotlinx.coroutines.flow.Flow

/** Single source of truth for notes and folders. UI never touches Room directly. */
class NoteRepository(private val dao: NoteDao) {

    val notes: Flow<List<Note>> = dao.observeAll()
    val folders: Flow<List<Folder>> = dao.observeFolders()

    suspend fun getNote(id: Long): Note? = dao.getById(id)

    /** Inserts or updates; returns the persisted id. Blank notes are still saved as drafts. */
    suspend fun save(note: Note): Long {
        val now = System.currentTimeMillis()
        return if (note.id == 0L) {
            dao.insert(note.copy(createdAt = now, updatedAt = now))
        } else {
            dao.update(note.copy(updatedAt = now))
            note.id
        }
    }

    suspend fun setPinned(note: Note, pinned: Boolean) =
        dao.update(note.copy(pinned = pinned))

    suspend fun setArchived(note: Note, archived: Boolean) =
        dao.update(note.copy(archived = archived, pinned = if (archived) false else note.pinned))

    suspend fun delete(note: Note) = dao.delete(note)

    suspend fun createFolder(name: String): Long =
        dao.insertFolder(Folder(name = name.trim()))

    suspend fun deleteFolder(folder: Folder) {
        dao.clearFolder(folder.id)
        dao.deleteFolder(folder)
    }

    suspend fun importNotes(notes: List<Note>) = dao.insertAll(notes)
}
