package app.tokkie.games

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import app.tokkie.data.db.Track
import java.io.File
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Finds a track's beats once (decode + [BeatAnalysis]) and caches them under filesDir/beatmaps. */
class BeatMaps(context: Context) {
    private val dir = File(context.filesDir, "beatmaps")
    private val lock = Mutex()

    suspend fun onsets(track: Track): List<Onset> =
        lock.withLock {
            withContext(Dispatchers.Default) {
                val cache = File(dir, "${track.id}-v$VERSION.txt")
                read(cache)?.let { return@withContext it }
                val (pcm, rate) = AudioDecoder.decodeMono(track.filePath, TARGET_RATE, MAX_MS)
                coroutineContext.ensureActive()
                val onsets = BeatAnalysis.detect(pcm, rate)
                dir.mkdirs()
                cache.writeText(onsets.joinToString("\n") { "${it.timeMs},${it.strength},${if (it.bass) 1 else 0}" })
                onsets
            }
        }

    fun forget(trackId: Long) {
        dir.listFiles { f -> f.name.startsWith("$trackId-") }?.forEach { it.delete() }
    }

    private fun read(file: File): List<Onset>? =
        runCatching {
            if (!file.exists()) return null
            file.readLines().filter { it.isNotBlank() }.map { line ->
                val (ms, s, b) = line.split(',')
                Onset(ms.toLong(), s.toFloat(), b == "1")
            }
        }.getOrNull()

    companion object {
        private const val VERSION = 1
        private const val TARGET_RATE = 11_025
        private const val MAX_MS = 10 * 60_000L
    }
}

/** Decodes an audio file to mono float PCM at roughly [targetRate] Hz with MediaCodec. */
object AudioDecoder {
    suspend fun decodeMono(path: String, targetRate: Int, maxMs: Long): Pair<FloatArray, Int> {
        val extractor = MediaExtractor()
        extractor.setDataSource(path)
        val trackIndex =
            (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("No audio stream in $path")
        extractor.selectTrack(trackIndex)
        val format = extractor.getTrackFormat(trackIndex)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()

        var out = FloatArray(1 shl 18)
        var size = 0
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var isFloat = false
        var factor = maxOf(1, rate / targetRate)
        var acc = 0f
        var accN = 0
        var shorts = ShortArray(0)
        var floats = FloatArray(0)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0 || extractor.sampleTime > maxMs * 1000) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        factor = maxOf(1, rate / targetRate)
                    }
                    outIdx >= 0 -> {
                        val buf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val frameCount = if (isFloat) info.size / 4 / channels else info.size / 2 / channels
                        val count = frameCount * channels
                        if (isFloat) {
                            if (floats.size < count) floats = FloatArray(count)
                            buf.asFloatBuffer().get(floats, 0, count)
                        } else {
                            if (shorts.size < count) shorts = ShortArray(count)
                            buf.asShortBuffer().get(shorts, 0, count)
                        }
                        for (i in 0 until frameCount) {
                            var sum = 0f
                            val base = i * channels
                            for (c in 0 until channels) sum += if (isFloat) floats[base + c] else shorts[base + c] / 32768f
                            acc += sum / channels
                            if (++accN == factor) {
                                if (size == out.size) out = out.copyOf(out.size * 2)
                                out[size++] = acc / factor
                                acc = 0f
                                accN = 0
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            extractor.release()
        }
        return out.copyOf(size) to rate / factor
    }
}
