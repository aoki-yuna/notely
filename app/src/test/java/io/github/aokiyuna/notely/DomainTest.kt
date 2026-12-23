package io.github.aokiyuna.notely

import io.github.aokiyuna.notely.data.Folder
import io.github.aokiyuna.notely.data.Note
import io.github.aokiyuna.notely.domain.ExportImport
import io.github.aokiyuna.notely.domain.Markdown
import io.github.aokiyuna.notely.domain.MarkdownBlock
import io.github.aokiyuna.notely.domain.NoteFilter
import io.github.aokiyuna.notely.domain.NoteListMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    @Test
    fun `parses headings lists quote code and divider`() {
        val blocks = Markdown.parse(
            """
            # Title
            Hello **world**, this is
            one paragraph.

            - first
            - second
            1. one
            > quoted
            ---
            ```
            val x = 1
            ```
            """.trimIndent(),
        )
        assertEquals(MarkdownBlock.Heading(1, "Title"), blocks[0])
        assertEquals(
            MarkdownBlock.Paragraph("Hello **world**, this is one paragraph."),
            blocks[1],
        )
        assertEquals(MarkdownBlock.Bullet("first"), blocks[2])
        assertEquals(MarkdownBlock.Numbered(1, "one"), blocks[4])
        assertEquals(MarkdownBlock.Quote("quoted"), blocks[5])
        assertEquals(MarkdownBlock.Divider, blocks[6])
        assertEquals(MarkdownBlock.Code("val x = 1"), blocks[7])
    }

    @Test
    fun `unterminated code fence still renders`() {
        val blocks = Markdown.parse("```\ncode without end")
        assertEquals(listOf(MarkdownBlock.Code("code without end")), blocks)
    }

    @Test
    fun `preview strips markdown and truncates`() {
        assertEquals("Title bold text", Markdown.plainPreview("# Title\n**bold** text"))
        assertTrue(Markdown.plainPreview("x".repeat(300)).length <= 141)
    }
}

class NoteFilterTest {
    private val notes = listOf(
        Note(id = 1, title = "Groceries", body = "milk", tags = "home", updatedAt = 10),
        Note(id = 2, title = "Kotlin notes", body = "coroutines", tags = "dev,kotlin", pinned = true, updatedAt = 5),
        Note(id = 3, title = "Old idea", body = "archive me", archived = true, updatedAt = 20),
        Note(id = 4, title = "Trip", body = "Fukuoka", folderId = 7, tags = "travel", updatedAt = 15),
    )

    @Test
    fun `pinned first then newest, archived hidden`() {
        val result = NoteFilter.apply(notes, "", null, null, NoteListMode.ACTIVE)
        assertEquals(listOf(2L, 4L, 1L), result.map { it.id })
    }

    @Test
    fun `search matches title body and tags case-insensitively`() {
        assertEquals(
            listOf(2L),
            NoteFilter.apply(notes, "COROUT", null, null, NoteListMode.ACTIVE).map { it.id },
        )
        assertEquals(
            listOf(1L),
            NoteFilter.apply(notes, "home", null, null, NoteListMode.ACTIVE).map { it.id },
        )
    }

    @Test
    fun `folder and tag filters combine`() {
        assertEquals(
            listOf(4L),
            NoteFilter.apply(notes, "", 7, "travel", NoteListMode.ACTIVE).map { it.id },
        )
        assertTrue(NoteFilter.apply(notes, "", 7, "dev", NoteListMode.ACTIVE).isEmpty())
    }

    @Test
    fun `archive mode shows only archived`() {
        assertEquals(
            listOf(3L),
            NoteFilter.apply(notes, "", null, null, NoteListMode.ARCHIVED).map { it.id },
        )
    }

    @Test
    fun `tags normalize`() {
        assertEquals("dev,kotlin", NoteFilter.normalizeTags(" #Dev, kotlin ,DEV,, "))
    }
}

class ExportImportTest {
    @Test
    fun `round trip preserves notes and folders`() {
        val folders = listOf(Folder(id = 7, name = "Travel"))
        val notes = listOf(
            Note(
                id = 4, title = "Trip", body = "# Fukuoka\n- ramen",
                folderId = 7, tags = "travel,food", pinned = true,
                createdAt = 100, updatedAt = 200,
            ),
            Note(id = 5, title = "Loose", body = "no folder"),
        )
        val result = ExportImport.parse(ExportImport.export(notes, folders))
        assertEquals(folders.map { it.name }, result.folders.map { it.name })
        assertEquals(2, result.notes.size)
        val trip = result.notes.first { it.title == "Trip" }
        assertEquals("# Fukuoka\n- ramen", trip.body)
        assertEquals(7L, trip.folderId)
        assertEquals(listOf("travel", "food"), trip.tagList)
        assertTrue(trip.pinned)
        assertEquals(null, result.notes.first { it.title == "Loose" }.folderId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects foreign json`() {
        ExportImport.parse("""{"app":"other","version":1,"notes":[]}""")
    }
}
