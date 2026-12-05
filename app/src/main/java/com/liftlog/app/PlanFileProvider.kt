package com.liftlog.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/** Gives the selected share target temporary read access to a cached plan attachment. */
class PlanFileProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = MIME_TYPE

    private fun file(uri: Uri): File {
        val parts = uri.pathSegments
        if(parts.size!=2 || !TOKEN.matches(parts[0])) throw FileNotFoundException()
        return File(directory(requireNotNull(context)),parts[0]+".json")
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if(mode!="r") throw FileNotFoundException("Plan attachments are read-only")
        return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor {
        val file = file(uri)
        if(!file.isFile) throw FileNotFoundException()
        val columns = projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(columns.toTypedArray()).apply {
            addRow(columns.map { column -> when(column) {
                OpenableColumns.DISPLAY_NAME -> uri.lastPathSegment
                OpenableColumns.SIZE -> file.length()
                else -> null
            } })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        internal const val MIME_TYPE = "application/json"
        private val TOKEN = Regex("[0-9a-f-]{36}")
        private fun directory(context: Context) = File(context.cacheDir,"shared-plans")

        internal fun publish(context: Context, title: String, bytes: ByteArray): Uri {
            val dir = directory(context).apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 7*86_400_000L
            dir.listFiles()?.filter { it.isFile && it.lastModified()<cutoff }?.forEach { it.delete() }
            val token = UUID.randomUUID().toString()
            File(dir,"$token.json").writeBytes(bytes)
            val name = title.replace(Regex("[^a-zA-Z0-9_-]+"),"-").trim('-').take(45)
            return Uri.Builder().scheme("content").authority(context.packageName+".plan-files")
                .appendPath(token).appendPath("LiftLog-${name.ifEmpty { "plan" }}.liftlog.json").build()
        }
    }
}
