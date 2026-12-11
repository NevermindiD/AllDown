package it.uvd.app.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

class ContrastTest {
    private fun lin(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun ratio(a: Color, b: Color) = (maxOf(lum(a), lum(b)) + 0.05) / (minOf(lum(a), lum(b)) + 0.05)

    @Test
    fun tokenPairsMeetWcag() {
        for ((name, c) in listOf("light" to UvdLight, "dark" to UvdDark)) {
            val text = listOf(
                "tx/bg" to (c.tx to c.bg), "tx/sf" to (c.tx to c.sf), "mu/sf" to (c.mu to c.sf), "mu/bg" to (c.mu to c.bg),
                "mu/pc" to (c.mu to c.pc), "on/ac" to (c.on to c.ac), "ac/sf" to (c.ac to c.sf), "ac/bg" to (c.ac to c.bg),
                "ok/sf" to (c.ok to c.sf), "er/ec" to (c.er to c.ec),
            )
            val ui = listOf("bi/sf" to (c.bi to c.sf), "ac/sf" to (c.ac to c.sf), "ac/tr" to (c.ac to c.tr))
            text.forEach { (n, p) -> assertTrue(ratio(p.first, p.second) >= 4.5, "$name text $n = ${ratio(p.first, p.second)}") }
            ui.forEach { (n, p) -> assertTrue(ratio(p.first, p.second) >= 3.0, "$name ui $n = ${ratio(p.first, p.second)}") }
        }
    }
}
