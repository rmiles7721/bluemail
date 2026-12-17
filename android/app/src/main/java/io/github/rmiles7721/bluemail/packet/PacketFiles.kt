package io.github.rmiles7721.bluemail.packet

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Case-insensitive view of an unpacked packet directory. */
class PacketDir(val dir: File) {
    private val files: Map<String, File> =
        (dir.listFiles() ?: emptyArray()).filter { it.isFile }.associateBy { it.name.lowercase() }

    fun find(name: String): File? = files[name.lowercase()]
    fun findByExtension(ext: String): List<File> =
        files.values.filter { it.name.lowercase().endsWith(".${ext.lowercase()}") }.sortedBy { it.name }
    fun names(): Collection<String> = files.values.map { it.name }
}

object Archive {
    private val ZIP = byteArrayOf(0x50, 0x4B)

    /** Unpack a ZIP packet into [dest] (flat; directory parts are dropped). */
    fun unzip(input: InputStream, dest: File) {
        dest.mkdirs()
        val buffered = input.buffered()
        buffered.mark(8)
        val sig = ByteArray(4)
        val n = buffered.read(sig)
        buffered.reset()
        if (n < 2 || sig[0] != ZIP[0] || sig[1] != ZIP[1]) {
            throw PacketException(
                when {
                    n >= 3 && sig[0] == 0x60.toByte() && sig[1] == 0xEA.toByte() -> "ARJ packets aren't supported yet. Set the BBS to ZIP."
                    n >= 4 && sig[2] == '-'.code.toByte() && sig[3] == 'l'.code.toByte() -> "LHA packets aren't supported yet. Set the BBS to ZIP."
                    else -> "This doesn't look like a ZIP packet."
                }
            )
        }
        ZipInputStream(buffered).use { zip ->
            var e: ZipEntry? = zip.nextEntry
            while (e != null) {
                if (!e.isDirectory) {
                    val name = e.name.substringAfterLast('/').substringAfterLast('\\')
                    if (name.isNotBlank() && name != "." && name != "..") {
                        File(dest, name).outputStream().use { zip.copyTo(it) }
                    }
                }
                e = zip.nextEntry
            }
        }
    }

    fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }
}

object PacketLoader {
    /** Detect and read an unpacked packet. */
    fun load(dir: File): Packet {
        val pd = PacketDir(dir)
        return when {
            pd.find("control.dat") != null && pd.find("messages.dat") != null -> QwkReader.read(pd)
            pd.findByExtension("inf").isNotEmpty() -> BlueWaveReader.read(pd)
            else -> throw PacketException(
                "Unknown packet format. Files: " + pd.names().joinToString().ifEmpty { "(none)" }
            )
        }
    }

    /** Build the reply packet bytes and its file name for [packet]'s BBS. */
    fun buildReplies(packet: Packet, replies: List<OutgoingReply>): Pair<String, ByteArray> =
        when (packet.format) {
            PacketFormat.QWK, PacketFormat.QWKE -> packet.replyFileName to QwkReplyWriter.write(packet, replies)
            PacketFormat.BLUE_WAVE -> packet.replyFileName to BlueWaveReplyWriter.write(packet, replies)
        }
}
