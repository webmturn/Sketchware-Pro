package pro.sketchware.activities.main.fragments.projects

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pro.sketchware.R

class SingleCopyTask(private val context: Context, private val callback: CallBackTask) {

    companion object {
        const val CACHE_DIRECTORY_PREFIX = "backup-import-"
    }

    interface CallBackTask {
        fun onCopyPreExecute()
        fun onCopyProgressUpdate(progress: Int)
        fun onCopyPostExecute(path: String, success: Boolean, error: String)
    }

    fun copyFile(uri: Uri) {
        CoroutineScope(Dispatchers.Main).launch {
            callback.onCopyPreExecute()
            val result = withContext(Dispatchers.IO) {
                copyFileInBackground(uri)
            }
            callback.onCopyPostExecute(result.first, result.second, result.third)
        }
    }

    private fun copyFileInBackground(uri: Uri): Triple<String, Boolean, String> {
        var pendingFile: File? = null
        try {
            val (displayName, size) = readMetadata(uri)
            val fileName = (displayName ?: uri.lastPathSegment)
                ?.substringAfterLast('/')
                ?.takeUnless { it.isBlank() || it == "." || it == ".." || '\u0000' in it }
                ?: "backup.swb"
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException(context.getString(R.string.copy_open_stream_failed))
            val file = input.buffered().use { source ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var count = source.read(buffer)
                if (count == -1) throw IOException(context.getString(R.string.copy_empty_file))

                // Keep the display name for the restore dialog and isolate imports with the same name.
                val folder = Files.createTempDirectory(context.cacheDir.toPath(), CACHE_DIRECTORY_PREFIX)
                val destination = folder.resolve(fileName).toFile()
                pendingFile = destination
                destination.outputStream().use { output ->
                    var copied = 0L
                    var lastProgress = -1
                    while (count != -1) {
                        output.write(buffer, 0, count)
                        copied += count
                        if (size != null && size > 0) {
                            val progress = (copied * 100.0 / size).toInt().coerceAtMost(100)
                            if (progress != lastProgress) callback.onCopyProgressUpdate(progress)
                            lastProgress = progress
                        }
                        count = source.read(buffer)
                    }
                }
                destination
            }
            pendingFile = null
            return Triple(file.absolutePath, true, "")
        } catch (error: Exception) {
            if (error !is IOException && error !is SecurityException) throw error
            return Triple("", false, error.message ?: context.getString(R.string.copy_unknown_error))
        } finally {
            pendingFile?.let {
                it.delete()
                it.parentFile?.delete()
            }
        }
    }

    private fun readMetadata(uri: Uri): Pair<String?, Long?> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            return null to uri.path?.let { File(it).length() }
        }
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null to null

        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                cursor.getLong(sizeIndex)
            } else {
                null
            }
            name to size
        } ?: (null to null)
    }
}
