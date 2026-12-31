package tricorder

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

/** What lies in a folder that the user has opened with the system's own picker. */
fun children(context: Context, at: Uri): List<Entry> {
    val id = if (DocumentsContract.isDocumentUri(context, at)) DocumentsContract.getDocumentId(at) else DocumentsContract.getTreeDocumentId(at); val out = mutableListOf<Entry>()
    val want = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
    context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(at, id), want, null, null, null)?.use { while (it.moveToNext()) out += Entry(it.getString(1) ?: continue, DocumentsContract.buildDocumentUriUsingTree(at, it.getString(0)), it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) }
    return out
}
fun nameOf(context: Context, uri: Uri): String? = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { it.moveToFirst(); it.getString(0) }
