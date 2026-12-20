package zeroapps.zerolabs.fyi

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Read-only access to the downloaded APK files, for the installer app that [ExternalInstaller] opens. */
class ApkProvider : ContentProvider() {
    companion object {
        private const val AUTHORITY = "zeroapps.zerolabs.fyi.apk"

        fun uriFor(file: File): Uri =
            Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(file.name).build()

        fun mimeOf(name: String): String =
            if (name.endsWith(".apk", ignoreCase = true)) "application/vnd.android.package-archive"
            else "application/octet-stream"
    }

    /** The file behind [uri]. The check keeps a crafted name from reaching files outside the APK folder. */
    private fun fileFor(uri: Uri): File {
        val context = context ?: throw FileNotFoundException("no context")
        val folder = apkFolder(context).canonicalFile
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no file name")
        val file = File(folder, name).canonicalFile
        if (file.parentFile != folder || !file.isFile) throw FileNotFoundException(name)
        return file
    }

    override fun onCreate() = true

    override fun getType(uri: Uri): String = mimeOf(uri.lastPathSegment.orEmpty())

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read only")
        return ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
                       sortOrder: String?): Cursor {
        val file = fileFor(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(columns)
        val row = cursor.newRow()
        for (column in columns) {
            when (column) {
                OpenableColumns.DISPLAY_NAME -> row.add(column, file.name)
                OpenableColumns.SIZE -> row.add(column, file.length())
            }
        }
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}

/** The cache folder that holds the APK file of the current install. */
internal fun apkFolder(ctx: Context) = File(ctx.cacheDir, "apk")
