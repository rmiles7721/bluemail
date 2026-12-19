package io.github.rmiles7721.bluemail.packet

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Text helpers for BBS packets: CP437 / Latin-1 / UTF-8 decoding and dates. */
object BbsText {
    const val QWK_NEWLINE = 227 // 0xE3, the QWK line separator ("π")
    const val SOFT_CR = 141

    private const val CP437_HIGH =
        "ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜ¢£¥₧ƒáíóúñÑªº¿⌐¬½¼¡«»" +
            "░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀" +
            "αßΓπΣσµτΦΘΩδ∞φε∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u00A0"

    init {
        check(CP437_HIGH.length == 128)
    }

    fun cp437(bytes: ByteArray, off: Int = 0, len: Int = bytes.size - off): String {
        val sb = StringBuilder(len)
        for (i in off until off + len) {
            val b = bytes[i].toInt() and 0xFF
            sb.append(if (b < 0x80) b.toChar() else CP437_HIGH[b - 0x80])
        }
        return sb.toString()
    }

    fun encodeCp437(text: String): ByteArray {
        val out = ByteArray(text.length)
        for ((i, c) in text.withIndex()) {
            out[i] = when {
                c.code < 0x80 -> c.code.toByte()
                else -> {
                    val idx = CP437_HIGH.indexOf(c)
                    if (idx >= 0) (idx + 0x80).toByte() else '?'.code.toByte()
                }
            }
        }
        return out
    }

    /**
     * Decode a message body. UTF-8 wins if the bytes are valid UTF-8 containing
     * multi-byte sequences; a CHRS/CHARSET kludge naming Latin-1 selects ISO-8859-1;
     * everything else is CP437, the BBS default.
     */
    fun decodeBody(bytes: ByteArray): String {
        if (hasHighBytes(bytes)) {
            utf8OrNull(bytes)?.let { return it }
            val head = String(bytes, Charsets.ISO_8859_1).uppercase(Locale.ROOT)
            if (Regex("(CHRS|CHARSET): *(LATIN-1|ISO-8859-1|CP1252)").containsMatchIn(head)) {
                return String(bytes, Charsets.ISO_8859_1)
            }
        }
        return cp437(bytes)
    }

    private fun hasHighBytes(b: ByteArray) = b.any { it < 0 }

    private fun utf8OrNull(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }

    /** Fixed-width, space padded field (QWK). */
    fun field(bytes: ByteArray, off: Int, len: Int): String =
        cp437(bytes, off, len).trimEnd(' ', '\u0000')

    /** NUL terminated field (Blue Wave). */
    fun cString(bytes: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && bytes[end].toInt() != 0) end++
        return decodeBody(bytes.copyOfRange(off, end)).trimEnd()
    }

    private val qwkDate = SimpleDateFormat("MM-dd-yy HH:mm", Locale.US)
    private val fidoDate = SimpleDateFormat("dd MMM yy  HH:mm:ss", Locale.US)

    fun parseDate(text: String): Long? {
        val t = text.trim()
        for (fmt in listOf(qwkDate, fidoDate)) {
            try {
                synchronized(fmt) {
                    fmt.isLenient = true
                    fmt.timeZone = TimeZone.getDefault()
                    fmt.set2DigitYearStart(java.util.Date(0)) // YY: 70..69 -> 1970..2069
                    return fmt.parse(t)?.time
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun qwkDate(millis: Long): String =
        SimpleDateFormat("MM-dd-yy HH:mm", Locale.US).format(java.util.Date(millis))

    /**
     * The FidoNet address a message came from, for a netmail reply: the MSGID kludge's
     * address, or else the one at the end of the " * Origin:" line.  Null if neither has one.
     */
    fun originAddress(body: String): String? {
        val addr = Regex("""(\d+:\d+/\d+(?:\.\d+)?)""")
        body.lineSequence().firstOrNull { it.startsWith("\u0001MSGID:") }?.let { line ->
            addr.find(line.substringAfter("MSGID:"))?.let { return it.groupValues[1] }
        }
        val origin = body.lineSequence().lastOrNull { it.trimStart().startsWith("* Origin:") } ?: return null
        return Regex("""\((\d+:\d+/\d+(?:\.\d+)?)(?:@[\w.-]+)?\)\s*$""").find(origin)?.groupValues?.get(1)
    }

    /** Hide FidoNet kludge (^A) lines and SEEN-BY lines from display. */
    fun stripKludges(body: String): String =
        body.lineSequence()
            .filterNot { it.startsWith('\u0001') || it.startsWith("SEEN-BY:") }
            .joinToString("\n")
            .trimEnd()

    /** Initials used for quoting, e.g. "John Smith" -> "JS". */
    fun initials(name: String): String {
        val parts = name.split(' ', '.', '_').filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "XX"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> (parts.first().take(1) + parts.last().take(1)).uppercase()
        }
    }

    /** Quote a body for a reply: " JS> line", keeping existing quote prefixes. */
    fun quote(from: String, body: String, width: Int = 76): String {
        val ini = initials(from)
        val out = StringBuilder()
        for (line in Ansi.strip(stripKludges(body)).lines()) {
            if (line.isBlank()) { out.append('\n'); continue }
            val quoted = Regex("^ ?[A-Za-z]{0,3}>").containsMatchIn(line)
            val prefix = if (quoted) " $ini>" else " $ini> "
            wrap(line, width - prefix.length).forEach { out.append(prefix).append(it).append('\n') }
        }
        return out.toString().trimEnd('\n')
    }

    private fun wrap(line: String, width: Int): List<String> {
        if (line.length <= width || width < 10) return listOf(line)
        val res = mutableListOf<String>()
        var rest = line
        while (rest.length > width) {
            var cut = rest.lastIndexOf(' ', width)
            if (cut <= 0) cut = width
            res += rest.substring(0, cut).trimEnd()
            rest = rest.substring(cut).trimStart()
        }
        if (rest.isNotEmpty()) res += rest
        return res
    }
}
