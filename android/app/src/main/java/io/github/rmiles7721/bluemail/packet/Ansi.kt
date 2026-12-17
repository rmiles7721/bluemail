package io.github.rmiles7721.bluemail.packet

/**
 * A small ANSI/VT100 screen for BBS messages and bulletins: an 80-column grid that
 * understands colours (SGR), cursor movement and clearing, so ANSI art lands where
 * the artist put it. Pure Kotlin so it can be unit tested; the UI turns the
 * resulting cells into styled text.
 */
object Ansi {
    private val CSI = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")

    /** True if the text contains ANSI escape sequences worth rendering. */
    fun hasAnsi(text: String) = text.contains("\u001B[")

    /** Text with all escape sequences removed (for quoting, search snippets). */
    fun strip(text: String): String = text.replace(CSI, "").replace("\u001B", "")

    /** Colour attribute of a cell. fg/bg are 0-15 (CGA/DOS palette) or 16-255 (xterm 256). */
    data class Attr(val fg: Int = 7, val bg: Int = 0, val bold: Boolean = false, val reverse: Boolean = false) {
        /** DOS convention: bold brightens the 8 basic foreground colours. */
        val effectiveFg: Int get() {
            val f = if (reverse) bg else fg
            return if (bold && f < 8) f + 8 else f
        }
        val effectiveBg: Int get() = if (reverse) fg else bg
    }

    class Cell(val ch: Char, val attr: Attr)

    class Screen(val width: Int, val rows: List<Array<Cell?>>) {
        /** Rows with trailing empty cells trimmed; null cells are blank with default colours. */
        fun lineCount() = rows.size
    }

    fun render(text: String, width: Int = 80, maxRows: Int = 5000): Screen {
        val rows = ArrayList<Array<Cell?>>()
        fun row(y: Int): Array<Cell?> {
            while (rows.size <= y) rows += arrayOfNulls<Cell>(width)
            return rows[y]
        }
        var x = 0
        var y = 0
        var attr = Attr()
        var savedX = 0
        var savedY = 0
        var pendingWrap = false
        var i = 0
        val n = text.length

        fun newline() { y++; pendingWrap = false }

        while (i < n && y < maxRows) {
            val c = text[i]
            when {
                c == '\u001B' && i + 1 < n && text[i + 1] == '[' -> {
                    // Parse CSI: params, intermediates, final byte
                    var j = i + 2
                    val start = j
                    while (j < n && text[j] in '0'..'?') j++
                    val params = text.substring(start, j)
                    while (j < n && text[j] in ' '..'/') j++
                    if (j >= n) { i = n; continue }
                    val final = text[j]
                    val private = params.startsWith("?") || params.startsWith("=") || params.startsWith(">")
                    val nums = if (private) emptyList()
                    else params.split(';').map { it.toIntOrNull() }
                    fun p(k: Int, def: Int) = nums.getOrNull(k)?.takeIf { it > 0 } ?: def
                    if (!private) when (final) {
                        'm' -> attr = sgr(attr, if (params.isEmpty()) listOf(0) else nums.map { it ?: 0 })
                        'A' -> { y = maxOf(0, y - p(0, 1)); pendingWrap = false }
                        'B' -> { y += p(0, 1); pendingWrap = false }
                        'C' -> { x = minOf(width - 1, x + p(0, 1)); pendingWrap = false }
                        'D' -> { x = maxOf(0, x - p(0, 1)); pendingWrap = false }
                        'E' -> { y += p(0, 1); x = 0; pendingWrap = false }
                        'F' -> { y = maxOf(0, y - p(0, 1)); x = 0; pendingWrap = false }
                        'G' -> { x = (p(0, 1) - 1).coerceIn(0, width - 1); pendingWrap = false }
                        'H', 'f' -> {
                            y = p(0, 1) - 1; x = (p(1, 1) - 1).coerceIn(0, width - 1); pendingWrap = false
                        }
                        'J' -> when (nums.getOrNull(0) ?: 0) {
                            2, 3 -> { rows.clear(); x = 0; y = 0; pendingWrap = false }
                            0 -> { // clear to end of screen
                                val r = row(y); for (k in x until width) r[k] = null
                                while (rows.size > y + 1) rows.removeAt(rows.lastIndex)
                            }
                            1 -> { for (k in 0 until y) rows.getOrNull(k)?.fill(null); val r = row(y); for (k in 0..x) r[k] = null }
                        }
                        'K' -> {
                            val r = row(y)
                            when (nums.getOrNull(0) ?: 0) {
                                0 -> for (k in x until width) r[k] = null
                                1 -> for (k in 0..x) r[k] = null
                                2 -> r.fill(null)
                            }
                        }
                        's' -> { savedX = x; savedY = y }
                        'u' -> { x = savedX; y = savedY; pendingWrap = false }
                        else -> {} // modes, scrolling regions, etc.: ignored
                    }
                    i = j + 1
                    continue
                }
                c == '\u001B' -> { i += 2; continue } // other escapes: skip ESC + one char
                c == '\r' -> { x = 0; pendingWrap = false }
                c == '\n' -> { newline(); x = 0 }
                c == '\t' -> { x = minOf(width - 1, (x / 8 + 1) * 8) }
                c == '\u001A' -> { i = n; continue } // SAUCE / EOF marker
                c.code < 32 && c != '\u0001' -> {} // other control codes
                else -> {
                    if (pendingWrap) { newline(); x = 0 }
                    row(y)[x] = Cell(c, attr)
                    if (x == width - 1) pendingWrap = true else x++
                }
            }
            i++
        }
        // Trim trailing blank rows
        while (rows.isNotEmpty() && rows.last().all { it == null || (it.ch == ' ' && it.attr.effectiveBg == 0) }) {
            rows.removeAt(rows.lastIndex)
        }
        return Screen(width, rows)
    }

    internal fun sgr(start: Attr, codes: List<Int>): Attr {
        var a = start
        var k = 0
        while (k < codes.size) {
            when (val c = codes[k]) {
                0 -> a = Attr()
                1 -> a = a.copy(bold = true)
                22 -> a = a.copy(bold = false)
                7 -> a = a.copy(reverse = true)
                27 -> a = a.copy(reverse = false)
                in 30..37 -> a = a.copy(fg = DOS_ORDER[c - 30])
                39 -> a = a.copy(fg = 7)
                in 40..47 -> a = a.copy(bg = DOS_ORDER[c - 40])
                49 -> a = a.copy(bg = 0)
                in 90..97 -> a = a.copy(fg = DOS_ORDER[c - 90] + 8)
                in 100..107 -> a = a.copy(bg = DOS_ORDER[c - 100] + 8)
                38, 48 -> if (codes.getOrNull(k + 1) == 5 && k + 2 < codes.size) {
                    val v = codes[k + 2].coerceIn(0, 255)
                    a = if (c == 38) a.copy(fg = v) else a.copy(bg = v)
                    k += 2
                } else if (codes.getOrNull(k + 1) == 2) {
                    k += 4 // truecolour: skip r;g;b (rare in BBS art)
                }
                else -> {} // blink, underline, italics: ignored
            }
            k++
        }
        return a
    }

    /** ANSI colour index (black, red, green, yellow, blue, magenta, cyan, white) to palette slot. */
    private val DOS_ORDER = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7)

    /** Classic VGA text-mode palette as ARGB, indexed in ANSI order (0 black … 7 white, 8-15 bright). */
    val PALETTE: IntArray = intArrayOf(
        0xFF000000.toInt(), 0xFFAA0000.toInt(), 0xFF00AA00.toInt(), 0xFFAA5500.toInt(),
        0xFF0000AA.toInt(), 0xFFAA00AA.toInt(), 0xFF00AAAA.toInt(), 0xFFAAAAAA.toInt(),
        0xFF555555.toInt(), 0xFFFF5555.toInt(), 0xFF55FF55.toInt(), 0xFFFFFF55.toInt(),
        0xFF5555FF.toInt(), 0xFFFF55FF.toInt(), 0xFF55FFFF.toInt(), 0xFFFFFFFF.toInt(),
    )

    /** ARGB for any colour index 0-255 (16 VGA + xterm 6x6x6 cube + greys). */
    fun argb(index: Int): Int = when {
        index < 16 -> PALETTE[index]
        index < 232 -> {
            val v = index - 16
            val steps = intArrayOf(0, 95, 135, 175, 215, 255)
            val r = steps[v / 36]; val g = steps[(v / 6) % 6]; val b = steps[v % 6]
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        else -> {
            val g = 8 + (index - 232) * 10
            (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
    }
}
