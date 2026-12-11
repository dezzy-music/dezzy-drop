package com.mochyy.mochymusic.downloader

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Use the system picker grant to index selected videos under Movies/Dezzy. */
internal suspend fun importVideoSelection(context: Context, files: List<Uri>, folder: Uri? = null): Int =
    withContext(Dispatchers.IO) {
        val sources = if (folder == null) files else videosInTree(context, folder)
        var imported = 0
        for (source in sources.distinct()) {
            val key = "imported:" + java.util.UUID.nameUUIDFromBytes(source.toString().toByteArray())
            val prefs = linkDownloadPrefs(context)
            val existing = prefs.getString(key, null)?.let(Uri::parse)
            if (existing != null && runCatching {
                    context.contentResolver.query(existing, arrayOf("_id"), null, null, null)
                        ?.use { it.moveToFirst() } == true
                }.getOrDefault(false)
            ) continue
            val output = importPickedVideo(context, source)
            prefs.edit().putString(key, output.toString()).apply()
            imported++
        }
        imported
    }

private fun videosInTree(context: Context, tree: Uri): List<Uri> {
    val resolver = context.contentResolver
    val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
    val visited = HashSet<String>()
    val files = ArrayList<Uri>()
    val idColumn = DocumentsContract.Document.COLUMN_DOCUMENT_ID
    val mimeColumn = DocumentsContract.Document.COLUMN_MIME_TYPE
    while (pending.isNotEmpty()) {
        val folder = pending.removeFirst()
        if (!visited.add(folder)) continue
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder)
        resolver.query(children, arrayOf(idColumn, mimeColumn), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val mime = cursor.getString(1)
                when {
                    mime == DocumentsContract.Document.MIME_TYPE_DIR -> pending.addLast(id)
                    mime?.startsWith("video/") == true -> files.add(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        }
    }
    return files
}
