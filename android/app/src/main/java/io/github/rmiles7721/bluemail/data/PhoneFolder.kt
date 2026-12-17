package io.github.rmiles7721.bluemail.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

/** The user-chosen phone folder (Storage Access Framework tree) that receives packet copies. */
object PhoneFolder {
    fun displayName(context: Context, uri: String): String? = runCatching {
        DocumentFile.fromTreeUri(context, Uri.parse(uri))?.name
    }.getOrNull()

    /** Stored "yyyyMMdd-HHmmss-REMOTE.QWK" -> "REMOTE-yyyyMMdd-HHmmss.QWK" */
    fun copyName(storedName: String): String {
        val stamp = storedName.take(15)
        val remote = storedName.drop(16).ifEmpty { return storedName }
        val dot = remote.lastIndexOf('.')
        return if (dot > 0) remote.substring(0, dot) + "-" + stamp + remote.substring(dot) else "$remote-$stamp"
    }

    /**
     * Copy a downloaded packet into the folder as e.g. "SHADOW9-20261217-0730.QWK".
     * Returns the file name written, or throws with a readable message.
     */
    fun savePacket(context: Context, uri: String, storedName: String, bytes: ByteArray): String {
        val dir = DocumentFile.fromTreeUri(context, Uri.parse(uri))
        if (dir == null || !dir.canWrite()) error("Can't write to the phone folder any more; choose it again in Edit BBS")
        val name = copyName(storedName)
        val file = dir.createFile("application/octet-stream", name) ?: error("Couldn't create $name in the phone folder")
        context.contentResolver.openOutputStream(file.uri)?.use { it.write(bytes) }
            ?: error("Couldn't write $name to the phone folder")
        return file.name ?: name
    }
}
