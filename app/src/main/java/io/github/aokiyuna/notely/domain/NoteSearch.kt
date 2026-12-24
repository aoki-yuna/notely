package io.github.aokiyuna.notely.domain

import io.github.aokiyuna.notely.data.Note
import java.text.Normalizer

data class SearchHit(val note: Note, val score: Int, val matchedTerms: Set<String>)

/**
 * Ranked full-text search. Terms are ANDed and match by token prefix (typing
 * "corout" finds "coroutines"); "quoted phrases" must appear verbatim, -term
 * excludes, tag:x / title:x restrict a term to one field. Matching is case-
 * and diacritic-insensitive ("cafe" finds "café").
 */
object NoteSearch {
    private val phrasePattern = Regex("\"([^\"]+)\"")
    private val separator = Regex("[^\\p{L}\\p{N}]+")
    private val combiningMarks = Regex("\\p{Mn}+")

    fun tokenize(text: String): List<String> =
        combiningMarks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
            .lowercase().split(separator).filter { it.isNotEmpty() }

    data class ParsedQuery(
        val terms: List<String> = emptyList(),
        val phrases: List<String> = emptyList(),
        val excluded: List<String> = emptyList(),
        val tagTerms: List<String> = emptyList(),
        val titleTerms: List<String> = emptyList(),
    ) {
        val isEmpty: Boolean
            get() = terms.isEmpty() && phrases.isEmpty() && excluded.isEmpty() &&
                tagTerms.isEmpty() && titleTerms.isEmpty()
    }

    fun parseQuery(raw: String): ParsedQuery {
        val phrases = phrasePattern.findAll(raw)
            .map { tokenize(it.groupValues[1]).joinToString(" ") }.filter { it.isNotEmpty() }.toList()
        val terms = mutableListOf<String>()
        val excluded = mutableListOf<String>()
        val tagTerms = mutableListOf<String>()
        val titleTerms = mutableListOf<String>()
        for (word in phrasePattern.replace(raw, " ").split(Regex("\\s+"))) {
            when {
                word.isEmpty() -> Unit
                word.startsWith("-") -> excluded += tokenize(word.drop(1))
                word.startsWith("tag:", ignoreCase = true) -> tagTerms += tokenize(word.drop(4))
                word.startsWith("title:", ignoreCase = true) -> titleTerms += tokenize(word.drop(6))
                else -> terms += tokenize(word)
            }
        }
        return ParsedQuery(terms, phrases, excluded, tagTerms, titleTerms)
    }

    fun rank(notes: List<Note>, rawQuery: String, nowMillis: Long = System.currentTimeMillis()): List<SearchHit> {
        val query = parseQuery(rawQuery)
        if (query.isEmpty) {
            return notes.sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })
                .map { SearchHit(it, 0, emptySet()) }
        }
        return notes.mapNotNull { score(it, query, nowMillis) }.sortedWith(
            compareByDescending<SearchHit> { it.score }.thenByDescending { it.note.pinned }
                .thenByDescending { it.note.updatedAt }.thenBy { it.note.id },
        )
    }

    private fun List<String>.hasPrefix(term: String): Boolean = any { it.startsWith(term) }

    private fun score(note: Note, query: ParsedQuery, nowMillis: Long): SearchHit? {
        val titleTokens = tokenize(note.title)
        val bodyTokens = tokenize(note.body)
        val tagTokens = note.tagList.flatMap { tokenize(it) }
        if (query.excluded.any { (titleTokens + bodyTokens + tagTokens).hasPrefix(it) }) return null
        if (!query.tagTerms.all { term -> note.tagList.any { it == term } }) return null
        if (!query.titleTerms.all { titleTokens.hasPrefix(it) }) return null

        var score = if (note.pinned) 3 else 0
        val matched = mutableSetOf<String>()
        for (term in query.terms) {
            score += when {
                term in titleTokens -> 10
                titleTokens.hasPrefix(term) -> 6
                term in tagTokens -> 8
                tagTokens.hasPrefix(term) -> 5
                term in bodyTokens -> 2 + minOf(bodyTokens.count { it == term } - 1, 3)
                bodyTokens.hasPrefix(term) -> 1
                else -> return null
            }
            matched += term
        }
        for (phrase in query.phrases) {
            score += when {
                phrase in titleTokens.joinToString(" ") -> 15
                phrase in bodyTokens.joinToString(" ") -> 8
                else -> return null
            }
            matched += phrase
        }
        score += query.titleTerms.size * 10 + query.tagTerms.size * 8
        matched += query.titleTerms + query.tagTerms
        val ageMillis = nowMillis - note.updatedAt
        score += when {
            ageMillis < 86_400_000L -> 2
            ageMillis < 7 * 86_400_000L -> 1
            else -> 0
        }
        return SearchHit(note, score, matched)
    }

}
