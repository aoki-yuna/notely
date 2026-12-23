package io.github.aokiyuna.notely.domain

import io.github.aokiyuna.notely.data.Note

enum class NoteListMode { ACTIVE, ARCHIVED }

object NoteFilter {

    fun normalizeTags(raw: String): String =
        raw.split(',')
            .map { it.trim().lowercase().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(",")

    fun apply(
        notes: List<Note>,
        query: String,
        folderId: Long?,
        tag: String?,
        mode: NoteListMode,
    ): List<Note> {
        val q = query.trim().lowercase()
        return notes.filter { note ->
            note.archived == (mode == NoteListMode.ARCHIVED) &&
                (folderId == null || note.folderId == folderId) &&
                (tag == null || tag in note.tagList) &&
                (q.isEmpty() ||
                    q in note.title.lowercase() ||
                    q in note.body.lowercase() ||
                    note.tagList.any { q in it })
        }.sortedWith(
            compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt },
        )
    }

    fun allTags(notes: List<Note>): List<String> =
        notes.flatMap { it.tagList }.distinct().sorted()
}
