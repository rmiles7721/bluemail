package io.github.rmiles7721.bluemail.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.rmiles7721.bluemail.packet.Ansi
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * ANSI text drawn on a fixed character grid, like a terminal: every column is exactly
 * the same width whatever glyph the font has, so box lines and ANSI art stay aligned.
 * 80 columns are fitted to the width (cells never narrower than [MIN_CELL_DP]; it
 * scrolls sideways on very narrow screens). Cells are 1:2, like VGA text mode.
 *
 * Two fingers pinch to zoom in (up to [MAX_ZOOM]x) and back out; one finger still
 * scrolls the message, and sideways once zoomed in.  Each message opens at 1x.
 *
 * A long press opens a menu: the link under the finger (open in the browser / copy),
 * copy all the text, or pick some of it to copy - the picture itself can't be selected.
 */
@Composable
fun AnsiText(text: String, modifier: Modifier = Modifier) {
    val screen = remember(text) { Ansi.render(text) }
    val plain = remember(text) { Ansi.strip(text) }
    val density = LocalDensity.current
    var zoom by remember(text) { mutableFloatStateOf(1f) }
    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    // long-press menu: null = closed; "" = no link under the finger
    var menuUrl by remember(text) { mutableStateOf<String?>(null) }
    var selecting by remember(text) { mutableStateOf(false) }
    menuUrl?.let { url ->
        AnsiTextMenu(plain, url.ifEmpty { null }, onSelect = { menuUrl = null; selecting = true }, onDismiss = { menuUrl = null })
    }
    if (selecting) SelectTextDialog(plain) { selecting = false }
    // Pinch zoom: watch every gesture before the scrollers (and the message pager) do; when
    // two or more fingers are down, take the gesture and zoom around the point between them.
    val pinch = Modifier.pointerInput(text) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    val step = event.calculateZoom()
                    val old = zoom
                    val new = (old * step).coerceIn(1f, MAX_ZOOM)
                    if (new != old) {
                        val cx = event.calculateCentroid(useCurrent = true).x
                        val target = ((hScroll.value + cx) * new / old - cx).roundToInt()
                        zoom = new
                        // after the next frame the canvas has its new width, so the scroll can reach it
                        scope.launch { withFrameNanos { }; hScroll.scrollTo(target.coerceAtLeast(0)) }
                    }
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    Surface(color = Color.Black, shape = MaterialTheme.shapes.medium, modifier = modifier.then(pinch)) {
        BoxWithConstraints(Modifier.padding(8.dp)) {
            val cols = screen.width
            val cellDp = maxOf(maxWidth / cols, MIN_CELL_DP.dp) * zoom
            val cellW = with(density) { cellDp.toPx() }
            val cellH = cellW * 2f
            val paint = remember(cellW) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.MONOSPACE
                    textSize = 100f
                    // Scale the font so a glyph is as wide as a cell...
                    textSize = 100f * cellW / measureText("M")
                    isAntiAlias = true
                    // ...but never taller than the cell.
                    if (fontSpacing > cellH) textSize *= cellH / fontSpacing
                }
            }
            val baseline = (cellH - (paint.descent() - paint.ascent())) / 2f - paint.ascent()
            Canvas(
                Modifier
                    .horizontalScroll(hScroll)
                    .width(cellDp * cols)
                    .height(cellDp * 2 * screen.rows.size.coerceAtLeast(1))
                    .semantics { contentDescription = plain }
                    .pointerInput(screen, cellW) {
                        detectTapGestures(onLongPress = { at ->
                            val col = (at.x / cellW).toInt()
                            val row = (at.y / cellH).toInt()
                            val rowText = { r: Int ->
                                screen.rows[r].joinToString("") { (it?.ch ?: ' ').toString() }.trimEnd()
                            }
                            menuUrl = Links.atCell(rowText, screen.rows.size, cols, row, col).orEmpty()
                        })
                    },
            ) {
                val c = drawContext.canvas.nativeCanvas
                val bgPaint = Paint()
                screen.rows.forEachIndexed { y, row ->
                    val top = y * cellH
                    for (x in 0 until cols) {
                        val cell = row[x] ?: continue
                        val left = x * cellW
                        val a = cell.attr
                        if (a.effectiveBg != 0) {
                            fill(c, bgPaint, Ansi.argb(a.effectiveBg), left, top, left + cellW, top + cellH)
                        }
                        val fg = Ansi.argb(a.effectiveFg)
                        when (cell.ch) {
                            ' ', '\u00A0' -> {}
                            // Block elements: draw as exact rectangles so they tile seamlessly.
                            '█' -> fill(c, bgPaint, fg, left, top, left + cellW, top + cellH)
                            '▀' -> fill(c, bgPaint, fg, left, top, left + cellW, top + cellH / 2)
                            '▄' -> fill(c, bgPaint, fg, left, top + cellH / 2, left + cellW, top + cellH)
                            '▌' -> fill(c, bgPaint, fg, left, top, left + cellW / 2, top + cellH)
                            '▐' -> fill(c, bgPaint, fg, left + cellW / 2, top, left + cellW, top + cellH)
                            else -> {
                                paint.color = fg
                                paint.isFakeBoldText = a.bold
                                c.drawText(cell.ch.toString(), left, top + baseline, paint)
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MIN_CELL_DP = 4.2f
private const val MAX_ZOOM = 4f

private fun fill(c: android.graphics.Canvas, p: Paint, color: Int, l: Float, t: Float, r: Float, b: Float) {
    p.color = color
    // Snap to whole pixels so neighbouring blocks tile without hairline seams.
    c.drawRect(kotlin.math.floor(l), kotlin.math.floor(t), kotlin.math.ceil(r), kotlin.math.ceil(b), p)
}
