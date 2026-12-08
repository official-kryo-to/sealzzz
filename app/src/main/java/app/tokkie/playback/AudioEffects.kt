package app.tokkie.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log

/**
 * The device's equalizer and bass boost on one audio session. Effects are optional hardware/
 * framework features: anything a device refuses is skipped quietly.
 */
class AudioEffects(private val sessionId: Int) {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null

    fun apply(preset: Int, bassStrength: Int) {
        if (preset >= 0) {
            val e = eq ?: runCatching { Equalizer(0, sessionId) }.onFailure { Log.w(TAG, "no equalizer", it) }.getOrNull()?.also { eq = it }
            e?.let { runCatching { if (preset < it.numberOfPresets) it.usePreset(preset.toShort()); it.enabled = true } }
        } else {
            eq?.let { runCatching { it.enabled = false } }
        }
        if (bassStrength > 0) {
            val b = bass ?: runCatching { BassBoost(0, sessionId) }.onFailure { Log.w(TAG, "no bass boost", it) }.getOrNull()?.also { bass = it }
            b?.let { runCatching { if (it.strengthSupported) it.setStrength(bassStrength.toShort()); it.enabled = true } }
        } else {
            bass?.let { runCatching { it.enabled = false } }
        }
    }

    fun release() {
        eq?.let { runCatching { it.release() } }
        bass?.let { runCatching { it.release() } }
        eq = null
        bass = null
    }

    companion object {
        private const val TAG = "AudioEffects"

        /** The device's equalizer preset names ("Rock", "Pop"…), or empty if it has none. */
        fun presetNames(): List<String> =
            runCatching {
                    val probe = Equalizer(0, 0)
                    try {
                        (0 until probe.numberOfPresets).map { probe.getPresetName(it.toShort()) }
                    } finally {
                        probe.release()
                    }
                }
                .getOrDefault(emptyList())
    }
}
