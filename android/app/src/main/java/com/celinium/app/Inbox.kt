package com.celinium.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.Locale

/** Only the directory explicitly picked in the system chooser is scanned. Never unlink originals. */
internal class Inbox(context: Context, private val library: Library) {
    private val resolver = context.contentResolver
    private val ledger = File(library.root, "inbox.json")
    private val observed = mutableMapOf<String,String>()
    private val failures = mutableMapOf<String,String>()
    private var processed = JSONObject()
    private var lastTree = ""
    private var lastFailure: String? = null
    private data class Entry(val id: String, val name: String, val type: String?, val size: Long,
                             val modified: Long, val flags: Int) {
        val stamp get() = "$size-$modified-$name"
        val directory get() = type == Document.MIME_TYPE_DIR
        val image get() = !directory && name.substringAfterLast('.', "").lowercase(Locale.ROOT) in
            setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
    }
    private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS)
    private fun list(tree: Uri): List<Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return resolver.query(children, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Entry(cursor.getString(0) ?: continue, cursor.getString(1) ?: continue,
                        cursor.getString(2), cursor.getLong(3), cursor.getLong(4), cursor.getInt(5)))
                }
            }
        } ?: error("无法读取收件箱，请重新选择。")
    }

    fun scan(today: LocalDate): Batch {
        val path = library.settings.inbox ?: return Batch()
        val tree = Uri.parse(path)
        if (lastTree != path) {
            observed.clear(); failures.clear(); lastTree = path; lastFailure = null
            processed = runCatching { JSONObject(ledger.readText()).takeIf { it.optString("tree") == path }?.getJSONObject("files") }
                .getOrNull() ?: JSONObject()
        }
        val children = try { list(tree) } catch (e: Exception) {
            val message = e.description()
            if (message == lastFailure) return Batch()
            lastFailure = message
            return Batch(errors = listOf(message))
        }
        lastFailure = null
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        var archive = children.firstOrNull { it.directory && it.name == "已收录" }?.let {
            DocumentsContract.buildDocumentUriUsingTree(tree, it.id)
        }
        val files = children.filter { it.image }
        val ids = files.mapTo(hashSetOf()) { it.id }
        observed.keys.retainAll(ids); failures.keys.retainAll(ids)
        var dirty = false
        for (id in processed.keys().asSequence().toList()) if (id !in ids) { processed.remove(id); dirty = true }
        var report = Batch()
        var processedCount = 0
        for (entry in files) {
            val old = observed.put(entry.id, entry.stamp)
            if (old != entry.stamp || entry.size == 0L || entry.stamp == processed.optString(entry.id) ||
                failures[entry.id] == entry.stamp) continue
            if (++processedCount > 8) break
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)
            val result = library.importUri(uri, today)
            report += result
            if (result.errors.isNotEmpty()) { failures[entry.id] = entry.stamp; continue }
            processed.put(entry.id, entry.stamp); dirty = true
            // Archive only on opt-in, when the provider can move atomically and the source is unchanged.
            if (library.settings.moveAfterImport) {
                try {
                    check((entry.flags and Document.FLAG_SUPPORTS_MOVE) != 0)
                    if (list(tree).none { it.id == entry.id && it.stamp == entry.stamp }) continue
                    val target = archive ?: DocumentsContract.createDocument(resolver, root, Document.MIME_TYPE_DIR, "已收录")
                        ?: error("无法创建归档目录")
                    archive = target
                    check(DocumentsContract.moveDocument(resolver, uri, root, target) != null)
                } catch (_: Exception) { report += Batch(errors = listOf("已收录，原文件保留在收件箱。")) }
            }
        }
        if (dirty) ledger.replaceWith { it.write(JSONObject().put("tree", path).put("files", processed).toString().toByteArray()) }
        return report
    }
    fun disconnect() {
        lastTree = ""; lastFailure = null; observed.clear(); failures.clear(); processed = JSONObject(); ledger.delete()
    }
}
