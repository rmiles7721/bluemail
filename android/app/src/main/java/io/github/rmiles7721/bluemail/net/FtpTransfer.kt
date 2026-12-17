package io.github.rmiles7721.bluemail.net

import io.github.rmiles7721.bluemail.data.BbsProfile
import io.github.rmiles7721.bluemail.data.FtpSecurity
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Duration

open class FtpException(message: String) : IOException(message)

/** The server had no packet for us (no matching file, 550, or an empty file): not an error for auto-sync. */
class NoNewMailException(message: String) : FtpException(message)

/**
 * Packet transfer over FTP/FTPS with a configurable port.
 * One connection per sync: upload the reply packet first (so the BBS imports
 * it before building the next packet), then download the new packet.
 */
class FtpTransfer(private val profile: BbsProfile) : AutoCloseable {
    private val ftp: FTPClient = when (profile.security) {
        FtpSecurity.NONE -> FTPClient()
        FtpSecurity.EXPLICIT -> FTPSClient(false)
        FtpSecurity.IMPLICIT -> FTPSClient(true)
    }

    fun connect(log: (String) -> Unit = {}) {
        ftp.connectTimeout = 20_000
        ftp.defaultTimeout = 30_000
        ftp.setDataTimeout(Duration.ofSeconds(60))
        ftp.controlEncoding = "UTF-8"
        log("Connecting to ${profile.host}:${profile.port}")
        try {
            ftp.connect(profile.host.trim(), profile.port)
        } catch (e: IOException) {
            throw FtpException("Can't reach ${profile.host}:${profile.port} (${e.message ?: e.javaClass.simpleName})")
        }
        if (!FTPReply.isPositiveCompletion(ftp.replyCode)) {
            val msg = ftp.replyString?.trim()
            ftp.disconnect()
            throw FtpException("Server refused the connection: $msg")
        }
        if (!ftp.login(profile.username, profile.password)) {
            throw FtpException("Login failed: ${ftp.replyString?.trim()}")
        }
        log("Logged in as ${profile.username}")
        (ftp as? FTPSClient)?.let {
            it.execPBSZ(0)
            it.execPROT("P")
        }
        if (profile.passive) ftp.enterLocalPassiveMode() else ftp.enterLocalActiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        if (profile.remoteDir.isNotBlank() && !ftp.changeWorkingDirectory(profile.remoteDir.trim())) {
            throw FtpException("Folder '${profile.remoteDir}' not found: ${ftp.replyString?.trim()}")
        }
    }

    fun list(): List<String> = ftp.listNames()?.toList().orEmpty()

    fun upload(name: String, bytes: ByteArray) {
        if (!ftp.storeFile(name, bytes.inputStream())) {
            throw FtpException("Upload of $name failed: ${ftp.replyString?.trim()}")
        }
    }

    /**
     * Download a file. [pattern] may start with a folder ("FSX_NODE/FSXNET.Z*"); the
     * folder is entered just for this download. A name with wildcards is matched
     * (case-insensitively) against the folder listing and the newest match wins; an
     * exact name is fetched directly, which also works for packets a BBS builds on
     * request and doesn't list.
     */
    fun download(pattern: String): Pair<String, ByteArray> {
        val p = pattern.trim().ifEmpty { "*.qwk" }
        val folder = p.substringBeforeLast('/', "")
        val filePattern = p.substringAfterLast('/')
        if (folder.isEmpty()) return downloadHere(filePattern)
        val home = ftp.printWorkingDirectory()
        if (!ftp.changeWorkingDirectory(folder)) {
            val dirs = list().take(15).joinToString()
            throw FtpException("Folder '$folder' not found on the BBS" + if (dirs.isNotEmpty()) " (found: $dirs)" else "")
        }
        try {
            return downloadHere(filePattern)
        } finally {
            if (home != null) ftp.changeWorkingDirectory(home)
        }
    }

    private fun downloadHere(p: String): Pair<String, ByteArray> {
        val name = if (p.contains('*') || p.contains('?')) {
            val rx = Regex(
                p.map { c -> when (c) { '*' -> ".*"; '?' -> "."; else -> Regex.escape(c.toString()) } }.joinToString(""),
                RegexOption.IGNORE_CASE,
            )
            // Prefer dates from a full listing (newest wins); fall back to plain names.
            val files = runCatching { ftp.listFiles()?.filterNotNull().orEmpty() }.getOrDefault(emptyList())
                .filter { it.isFile && rx.matches(it.name.substringAfterLast('/')) }
            files.maxWithOrNull(compareBy({ it.timestamp?.timeInMillis ?: 0L }, { it.name }))?.name?.substringAfterLast('/')
                ?: run {
                    val names = list().map { it.substringAfterLast('/') }
                    names.filter { rx.matches(it) }.maxOrNull()
                        ?: throw NoNewMailException(
                            "No file matching $p on the server" +
                                (if (names.isEmpty()) "." else " (found: ${names.take(8).joinToString()})") +
                                " If the BBS builds the packet on request, enter its exact name, e.g. MYBBS.QWK."
                        )
                }
        } else p
        val out = ByteArrayOutputStream()
        if (!ftp.retrieveFile(name, out)) {
            val reply = ftp.replyString?.trim()
            if (ftp.replyCode == 550) throw NoNewMailException("No new mail ($name: $reply)")
            throw FtpException("Download of $name failed: $reply")
        }
        if (out.size() == 0) throw NoNewMailException("No new mail ($name is empty)")
        return name to out.toByteArray()
    }

    override fun close() {
        try { if (ftp.isConnected) { ftp.logout(); ftp.disconnect() } } catch (_: IOException) {}
    }
}
