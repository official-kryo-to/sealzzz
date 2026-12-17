package app.tokkie.games

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Audio sync calibration: the player taps along to a click track and the median timing error is
 * the delay between the sound being played and being heard (Bluetooth, speakers).
 */
object Calibration {
    const val PERIOD_MS = 600L
    const val FIRST_CLICK_MS = 1_200L
    const val CLICKS = 24
    /** Taps on the first clicks are ignored: people need a few beats to lock in. */
    const val WARMUP_CLICKS = 4
    const val TAPS_NEEDED = 12

    val endMs get() = FIRST_CLICK_MS + PERIOD_MS * CLICKS

    /** Signed error of a tap at song time [t] against the nearest click (late is positive). */
    fun errorOf(t: Long): Long? {
        val k = Math.round((t - FIRST_CLICK_MS).toDouble() / PERIOD_MS)
        if (k < WARMUP_CLICKS || k >= CLICKS) return null
        return t - (FIRST_CLICK_MS + k * PERIOD_MS)
    }

    sealed interface Outcome {
        data class Offset(val ms: Int, val spreadMs: Int) : Outcome
        data object TooFewTaps : Outcome
        data object TooUneven : Outcome
    }

    /** The offset to use, from tap errors: the median, if the taps were steady enough to trust. */
    fun result(errors: List<Long>): Outcome {
        if (errors.size < TAPS_NEEDED) return Outcome.TooFewTaps
        val sorted = errors.sorted()
        val median = sorted[sorted.size / 2]
        val mad = errors.map { abs(it - median) }.sorted()[errors.size / 2]
        if (mad > 70) return Outcome.TooUneven
        return Outcome.Offset(((median + 2) / 5 * 5).toInt().coerceIn(-300, 400), mad.toInt())
    }

    /** Writes the click track as a 16-bit mono WAV (an accented click every 4 beats). */
    fun writeClickTrack(file: File, sampleRate: Int = 44_100) {
        val totalMs = endMs + 800
        val n = (totalMs * sampleRate / 1000).toInt()
        val pcm = ShortArray(n)
        for (k in 0 until CLICKS) {
            val start = ((FIRST_CLICK_MS + k * PERIOD_MS) * sampleRate / 1000).toInt()
            val freq = if (k % 4 == 0) 1_760.0 else 1_320.0
            val len = sampleRate * 40 / 1000
            for (i in 0 until len) {
                val idx = start + i
                if (idx >= n) break
                val tt = i.toDouble() / sampleRate
                val v = sin(2 * PI * freq * tt) * exp(-tt * 90.0) * 0.8
                pcm[idx] = (v * Short.MAX_VALUE).toInt().toShort()
            }
        }
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            val dataLen = n * 2
            fun i32(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun i16(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            f.writeBytes("RIFF"); i32(36 + dataLen); f.writeBytes("WAVE")
            f.writeBytes("fmt "); i32(16); i16(1); i16(1); i32(sampleRate); i32(sampleRate * 2); i16(2); i16(16)
            f.writeBytes("data"); i32(dataLen)
            val bytes = ByteArray(dataLen)
            for (i in 0 until n) {
                bytes[i * 2] = pcm[i].toInt().toByte()
                bytes[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte()
            }
            f.write(bytes)
        }
    }
}
