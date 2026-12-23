package io.github.aokiyuna.notely.domain

import io.github.aokiyuna.notely.data.Folder
import io.github.aokiyuna.notely.data.Note
import org.json.JSONArray
import org.json.JSONObject

/**
 * Portable JSON backup format, version 1. The same schema is read and written
 * by the notely-cli companion tool.
 */
object ExportImport {
    const val FORMAT_VERSION = 1

    fun export(notes: List<Note>, folders: List<Folder>): String {
        val root = JSONObject()
        root.put("app", "notely")
        root.put("version", FORMAT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        val folderArray = JSONArray()
        folders.forEach { folder ->
            folderArray.put(JSONObject().put("id", folder.id).put("name", folder.name))
        }
        root.put("folders", folderArray)

        val noteArray = JSONArray()
        notes.forEach { note ->
            noteArray.put(
                JSONObject()
                    .put("id", note.id)
                    .put("title", note.title)
                    .put("body", note.body)
                    .put("folderId", note.folderId ?: JSONObject.NULL)
                    .put("tags", JSONArray(note.tagList))
                    .put("pinned", note.pinned)
                    .put("archived", note.archived)
                    .put("createdAt", note.createdAt)
                    .put("updatedAt", note.updatedAt),
            )
        }
        root.put("notes", noteArray)
        return root.toString(2)
    }

    data class ImportResult(val notes: List<Note>, val folders: List<Folder>)

    fun parse(json: String): ImportResult {
        val root = JSONObject(json)
        require(root.optString("app") == "notely") { "Not a Notely backup" }
        val version = root.optInt("version", 0)
        require(version in 1..FORMAT_VERSION) { "Unsupported backup version: $version" }

        val folders = mutableListOf<Folder>()
        val folderArray = root.optJSONArray("folders") ?: JSONArray()
        for (i in 0 until folderArray.length()) {
            val o = folderArray.getJSONObject(i)
            folders += Folder(id = o.optLong("id"), name = o.getString("name"))
        }

        val notes = mutableListOf<Note>()
        val noteArray = root.optJSONArray("notes") ?: JSONArray()
        for (i in 0 until noteArray.length()) {
            val o = noteArray.getJSONObject(i)
            val tags = o.optJSONArray("tags") ?: JSONArray()
            notes += Note(
                id = o.optLong("id"),
                title = o.optString("title"),
                body = o.optString("body"),
                folderId = if (o.isNull("folderId")) null else o.optLong("folderId"),
                tags = NoteFilter.normalizeTags(
                    (0 until tags.length()).joinToString(",") { tags.optString(it) },
                ),
                pinned = o.optBoolean("pinned"),
                archived = o.optBoolean("archived"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            )
        }
        return ImportResult(notes, folders)
    }
}
