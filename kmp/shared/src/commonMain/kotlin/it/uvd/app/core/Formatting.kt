package it.uvd.app.core

import kotlin.math.roundToLong

/** 12345678 -> "11.8 MB". */
fun formatSize(size: Double): String {
    var value = size
    for (unit in listOf("B", "KB", "MB", "GB")) {
        if (value < 1024.0) return "${oneDecimal(value)} $unit"
        value /= 1024.0
    }
    return "${oneDecimal(value)} TB"
}

fun formatSize(size: Long): String = formatSize(size.toDouble())

private fun oneDecimal(v: Double): String {
    val tenths = (v * 10).roundToLong()
    return "${tenths / 10}.${tenths % 10}"
}

/** 75 -> "01:15", 3725 -> "01:02:05"; null, negative or NaN -> "--:--". */
fun formatDuration(seconds: Double?): String {
    if (seconds == null || seconds.isNaN() || seconds < 0) return "--:--"
    val total = seconds.toLong()
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (h > 0) "${two(h)}:${two(m)}:${two(s)}" else "${two(m)}:${two(s)}"
}

/** Moving average of a learned speed: the first sample is taken as is, then old and new weigh the same. */
fun blendSpeed(old: Double?, measured: Double): Double = if (old == null) measured else old * 0.5 + measured * 0.5

/** 40 -> "meno di un minuto", 150 -> "circa 3 min", 4500 -> "circa 1 h 15 min". */
fun formatEta(seconds: Double): String {
    if (seconds < 60) return "meno di un minuto"
    val min = kotlin.math.ceil(seconds / 60).toLong()
    return if (min < 60) "circa $min min" else "circa ${min / 60} h ${min % 60} min"
}
