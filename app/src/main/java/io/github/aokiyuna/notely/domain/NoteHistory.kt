package io.github.aokiyuna.notely.domain

import io.github.aokiyuna.notely.data.Note

/** Snapshot of a note's editable content before an edit replaced it. */
data class NoteVersion(
    val noteId: Long,
    val title: String,
    val body: String,
    val tags: String,
    val savedAtMillis: Long,
    val revision: Long,
)

enum class DiffKind { CONTEXT, ADDED, REMOVED }

data class DiffLine(val kind: DiffKind, val text: String)

data class DiffSummary(val added: Int, val removed: Int, val unchanged: Int) {
    /** 0.0 = identical, 1.0 = nothing in common. */
    val changedRatio: Double
        get() {
            val total = added + removed + unchanged
            return if (total == 0) 0.0 else (added + removed).toDouble() / total
        }
}

/** Bounded in-memory version history, newest first per note; identical
 * consecutive snapshots are deduplicated. Session-scoped (not persisted);
 * restores go through save(), so a restore can itself be undone. */
class NoteHistory(private val maxPerNote: Int = 20) {
    init { require(maxPerNote > 0) { "maxPerNote must be positive" } }

    private val versionsByNote = mutableMapOf<Long, ArrayDeque<NoteVersion>>()
    private var nextRevision = 1L

    /** Records [note] as it was before an edit; null if unchanged since last. */
    @Synchronized
    fun record(note: Note, savedAtMillis: Long): NoteVersion? {
        val versions = versionsByNote.getOrPut(note.id) { ArrayDeque() }
        val latest = versions.firstOrNull()
        if (latest != null && latest.title == note.title && latest.body == note.body &&
            latest.tags == note.tags
        ) {
            return null
        }
        val version = NoteVersion(note.id, note.title, note.body, note.tags, savedAtMillis, nextRevision++)
        versions.addFirst(version)
        while (versions.size > maxPerNote) versions.removeLast()
        return version
    }

    @Synchronized
    fun versions(noteId: Long): List<NoteVersion> = versionsByNote[noteId]?.toList() ?: emptyList()

    @Synchronized
    fun clear(noteId: Long) { versionsByNote.remove(noteId) }

    /** Content of [version] applied to [current], keeping pin/archive/folder. */
    fun restore(version: NoteVersion, current: Note): Note {
        require(version.noteId == current.id) { "Version belongs to a different note" }
        return current.copy(title = version.title, body = version.body, tags = version.tags)
    }
}

object NoteDiff {
    // Above this many line pairs the LCS table is wasteful; fall back to a
    // coarse prefix/suffix diff that is still exact about what changed.
    private const val MAX_LCS_CELLS = 250_000

    fun diff(oldText: String, newText: String): List<DiffLine> {
        val old = oldText.lines()
        val new = newText.lines()
        if (old.size.toLong() * new.size > MAX_LCS_CELLS) return coarseDiff(old, new)
        // LCS lengths table, filled back to front.
        val lcs = Array(old.size + 1) { IntArray(new.size + 1) }
        for (i in old.indices.reversed()) {
            for (j in new.indices.reversed()) {
                lcs[i][j] = if (old[i] == new[j]) lcs[i + 1][j + 1] + 1
                else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        val result = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < old.size && j < new.size) {
            when {
                old[i] == new[j] -> { result += DiffLine(DiffKind.CONTEXT, old[i]); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { result += DiffLine(DiffKind.REMOVED, old[i]); i++ }
                else -> { result += DiffLine(DiffKind.ADDED, new[j]); j++ }
            }
        }
        while (i < old.size) { result += DiffLine(DiffKind.REMOVED, old[i]); i++ }
        while (j < new.size) { result += DiffLine(DiffKind.ADDED, new[j]); j++ }
        return result
    }

    private fun coarseDiff(old: List<String>, new: List<String>): List<DiffLine> {
        var prefix = 0
        while (prefix < minOf(old.size, new.size) && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < minOf(old.size, new.size) - prefix &&
            old[old.lastIndex - suffix] == new[new.lastIndex - suffix]) suffix++
        fun lines(kind: DiffKind, texts: List<String>) = texts.map { DiffLine(kind, it) }
        return lines(DiffKind.CONTEXT, old.take(prefix)) +
            lines(DiffKind.REMOVED, old.subList(prefix, old.size - suffix)) +
            lines(DiffKind.ADDED, new.subList(prefix, new.size - suffix)) +
            lines(DiffKind.CONTEXT, old.takeLast(suffix))
    }

    fun summarize(lines: List<DiffLine>): DiffSummary = DiffSummary(
        added = lines.count { it.kind == DiffKind.ADDED },
        removed = lines.count { it.kind == DiffKind.REMOVED },
        unchanged = lines.count { it.kind == DiffKind.CONTEXT },
    )

    fun summarize(oldText: String, newText: String): DiffSummary = summarize(diff(oldText, newText))
}
