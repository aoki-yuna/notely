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
        val scoped = notes.filter { note ->
            note.archived == (mode == NoteListMode.ARCHIVED) &&
                (folderId == null || note.folderId == folderId) &&
                (tag == null || tag in note.tagList)
        }
        // Blank query keeps the pinned/recency list order; a real query is
        // ranked by relevance (see NoteSearch for the query syntax).
        return if (query.isBlank()) {
            scoped.sortedWith(
                compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt },
            )
        } else {
            NoteSearch.rank(scoped, query).map { it.note }
        }
    }

    fun allTags(notes: List<Note>): List<String> =
        notes.flatMap { it.tagList }.distinct().sorted()
}
