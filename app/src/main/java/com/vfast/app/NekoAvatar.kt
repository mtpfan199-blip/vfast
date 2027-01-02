package com.vfast.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** The pixel cat Neko draws for an account, from the same code as the website (ui/app.js). */
object NekoCat {
    private val CAT = arrayOf(
        ".k.........k.",
        "kFk.......kFk",
        "kPFk.....kFPk",
        "kFFFkkkkkFFFk",
        "kFFFFFFFFFFFk",
        "kFFFFFFFFFFFk",
        "kFEEFFFFFEEFk",
        "kFEwFFFFFEwFk",
        "kbbFFFnFFFbbk",
        "kFFFmFmFmFFFk",
        ".kFFFmFmFFFk.",
        "..kkkkkkkkk..",
    )
    private val FUR = arrayOf(
        arrayOf("#f5a35b", "#c8702e"), arrayOf("#9aa3b5", "#6b7385"), arrayOf("#fff6ea", "#e0cdb4"),
        arrayOf("#3a3346", "#211c2a"), arrayOf("#f2d7a6", "#c9a66d"), arrayOf("#c98a5a", "#8f5a36"),
        arrayOf("#b9c8ff", "#8091d6"), arrayOf("#ffb3cf", "#d97aa0"), arrayOf("#e8e0d0", "#ff9a4d"),
    )
    private val EYES = arrayOf("#2e8a4a", "#2a7fd4", "#d48a12", "#8a4fd0", "#d0405f")
    private val BEHIND = arrayOf("#ffe6a8", "#cdeeff", "#ffd6e6", "#d9f5c9", "#e6dcff", "#ffe0cc")

    class Art(val grid: Array<CharArray>, val colours: Map<Char, Long>, val behind: Long)

    private fun parse(hex: String): Long = android.graphics.Color.parseColor(hex).toLong()

    fun art(seed: String): Art {
        var x = -2128831035 // 2166136261 as a signed 32 bit int
        for (c in seed) {
            x = (x xor c.code) * 16777619
        }
        fun pick(n: Int): Int {
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            val u = x.toLong() and 0xFFFFFFFFL
            return ((u * n) / 4294967296L).toInt()
        }
        val fur = FUR[pick(9)]
        val eye = EYES[pick(5)]
        val behind = BEHIND[pick(6)]
        val pattern = pick(4)
        val wears = pick(4)
        val black = fur[0] == "#3a3346"
        val g = Array(CAT.size) { CAT[it].toCharArray() }
        fun put(c: Char, vararg cells: Pair<Int, Int>) {
            for ((row, col) in cells) g[row][col] = c
        }
        if (pattern == 1) put('D', 4 to 5, 4 to 7, 5 to 6, 4 to 3, 4 to 9)
        if (pattern == 2) for (row in 4 until 9) for (c in 1 until 5) if (g[row][c] == 'F') g[row][c] = 'D'
        if (pattern == 3) put('w', 8 to 5, 8 to 7, 9 to 5, 9 to 7, 10 to 6)
        if (wears == 1) {
            put('A', 1 to 5, 1 to 7, 2 to 5, 2 to 7)
            put('B', 2 to 6)
        }
        if (wears == 2) put('G', 1 to 6, 2 to 6, 1 to 7)
        if (wears == 3) put('Q', 1 to 4, 1 to 6, 1 to 8, 2 to 4, 2 to 5, 2 to 6, 2 to 7, 2 to 8)
        val colours = mapOf(
            'k' to parse("#2a1830"),
            'F' to parse(fur[0]),
            'D' to parse(fur[1]),
            'P' to parse("#ff9cc2"),
            'E' to parse(if (black) "#ffd44a" else eye),
            'w' to parse("#ffffff"),
            'b' to parse("#ff9cc2"),
            'n' to parse("#ff6f9a"),
            'm' to parse(if (black) "#ffe6f0" else "#5a2030"),
            'A' to parse("#ff6f9a"),
            'B' to parse("#e0477f"),
            'G' to parse("#5fc26a"),
            'Q' to parse("#ffd44a"),
        )
        return Art(g, colours, parse(behind))
    }

    /** The cat drawn into a 600 × 560 PNG, or any size that is a multiple of 15 × 14 cells. */
    fun bitmap(seed: String, width: Int = 600, height: Int = 560): Bitmap {
        val art = art(seed)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(art.behind.toInt())
        val cw = width / 15f
        val ch = height / 14f
        val paint = Paint()
        paint.isAntiAlias = false
        for (y in art.grid.indices) {
            for (x in art.grid[y].indices) {
                val cell = art.grid[y][x]
                if (cell == '.') continue
                paint.color = (art.colours[cell] ?: continue).toInt()
                canvas.drawRect((x + 1) * cw, (y + 2) * ch, (x + 2) * cw, (y + 3) * ch, paint)
            }
        }
        return out
    }
}

@Composable
fun NekoCatView(seed: String, modifier: Modifier = Modifier, pixelated: Boolean = true) {
    val art = remember(seed) { NekoCat.art(seed) }
    Canvas(modifier) {
        val cw = size.width / 15f
        val ch = size.height / 14f
        // The cat has 15 × 14 cells: the 13 × 12 drawing sits at (1, 2) with a margin for the ears.
        drawRect(Color(art.behind.toInt()), size = size)
        for (y in art.grid.indices) {
            for (x in art.grid[y].indices) {
                val cell = art.grid[y][x]
                if (cell == '.') continue
                val c = art.colours[cell] ?: continue
                drawRect(
                    color = Color(c.toInt()),
                    topLeft = Offset((x + 1) * cw, (y + 2) * ch),
                    size = Size(cw + 0.5f, ch + 0.5f),
                )
            }
        }
    }
}

fun catBitmap(seed: String): ImageBitmap = NekoCat.bitmap(seed).asImageBitmap()
