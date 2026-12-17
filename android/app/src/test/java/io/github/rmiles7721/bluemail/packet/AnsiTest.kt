package io.github.rmiles7721.bluemail.packet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsiTest {
    private fun line(s: Ansi.Screen, y: Int) = s.rows[y].joinToString("") { (it?.ch ?: ' ').toString() }.trimEnd()

    @Test fun coloursAndBold() {
        val s = Ansi.render("\u001B[1;31mRED\u001B[0m plain \u001B[44;33mY\u001B[m")
        assertEquals("RED plain Y", line(s, 0))
        val r = s.rows[0][0]!!.attr
        assertEquals(9, r.effectiveFg) // bold red -> bright red
        assertEquals(7, s.rows[0][4]!!.attr.effectiveFg)
        val y = s.rows[0][10]!!.attr
        assertEquals(3, y.effectiveFg); assertEquals(4, y.effectiveBg)
    }

    @Test fun cursorMovementPlacesArt() {
        // Draw "B" at row 3 col 10, then go home and draw "A", forward 5 and "C".
        val s = Ansi.render("\u001B[2J\u001B[3;10HB\u001B[HA\u001B[5CC")
        assertEquals("A     C", line(s, 0))
        assertEquals("         B", line(s, 2))
    }

    @Test fun autowrapAt80AndSaveRestore() {
        val s = Ansi.render("x".repeat(80) + "y\u001B[s\u001B[1;1HZ\u001B[uw")
        assertEquals("Z" + "x".repeat(79), line(s, 0))
        assertEquals("yw", line(s, 1))
    }

    @Test fun exactlyEightyColumnsThenNewlineIsOneLine() {
        // Common in ANSI art: 80 chars followed by CRLF must not produce a blank line.
        val s = Ansi.render("a".repeat(80) + "\r\nb")
        assertEquals(2, s.lineCount())
        assertEquals("b", line(s, 1))
    }

    @Test fun stripAndDetect() {
        assertTrue(Ansi.hasAnsi("x\u001B[0my"))
        assertFalse(Ansi.hasAnsi("plain"))
        assertEquals("Hello", Ansi.strip("\u001B[1;32mHel\u001B[0mlo"))
        assertEquals(" AB> Hello", BbsText.quote("Al Bundy", "\u001B[31mHello\u001B[0m"))
    }

    @Test fun xterm256() {
        val s = Ansi.render("\u001B[38;5;196mX")
        assertEquals(196, s.rows[0][0]!!.attr.fg)
        assertEquals(0xFFFF0000.toInt(), Ansi.argb(196))
    }
}
