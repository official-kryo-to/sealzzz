package app.tokkie.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioFormat(val ext: String, val label: String) {
    M4A("m4a", "M4A (AAC)"),
    MP3("mp3", "MP3"),
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class YtDlpChannel(val label: String) { STABLE("Stable"), NIGHTLY("Nightly") }

enum class LibrarySort(val label: String) { RECENT("Recently added"), TITLE("Title"), ARTIST("Artist") }

/** Small wrapper around SharedPreferences with observable values for the UI. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("tokkie", Context.MODE_PRIVATE)

    private fun <T> state(read: () -> T) = MutableStateFlow(read())

    private val _audioFormat = state { enumOr(KEY_FORMAT, AudioFormat.M4A) }
    val audioFormat: StateFlow<AudioFormat> = _audioFormat.asStateFlow()

    fun setAudioFormat(value: AudioFormat) = putEnum(KEY_FORMAT, value, _audioFormat)

    private val _theme = state { enumOr(KEY_THEME, ThemeMode.SYSTEM) }
    val themeMode: StateFlow<ThemeMode> = _theme.asStateFlow()

    fun setThemeMode(value: ThemeMode) = putEnum(KEY_THEME, value, _theme)

    private val _dynamicColor = state { sp.getBoolean(KEY_DYNAMIC, false) }
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    fun setDynamicColor(value: Boolean) {
        sp.edit { putBoolean(KEY_DYNAMIC, value) }
        _dynamicColor.value = value
    }

    private val _channel = state { enumOr(KEY_CHANNEL, YtDlpChannel.STABLE) }
    val ytDlpChannel: StateFlow<YtDlpChannel> = _channel.asStateFlow()

    fun setYtDlpChannel(value: YtDlpChannel) = putEnum(KEY_CHANNEL, value, _channel)

    private val _sort = state { enumOr(KEY_SORT, LibrarySort.RECENT) }
    val librarySort: StateFlow<LibrarySort> = _sort.asStateFlow()

    fun setLibrarySort(value: LibrarySort) = putEnum(KEY_SORT, value, _sort)

    /** Playlist new downloads go to (null = library only). */
    private val _targetPlaylist = state { sp.getLong(KEY_TARGET_PLAYLIST, -1L).takeIf { it > 0 } }
    val targetPlaylistId: StateFlow<Long?> = _targetPlaylist.asStateFlow()

    fun setTargetPlaylistId(id: Long?) {
        sp.edit { putLong(KEY_TARGET_PLAYLIST, id ?: -1L) }
        _targetPlaylist.value = id
    }

    private val _simulateFailure = state { sp.getBoolean(KEY_SIMULATE_FAILURE, false) }
    /** Test switch: makes the next download fail with a fake extractor error. */
    val simulateExtractorFailure: StateFlow<Boolean> = _simulateFailure.asStateFlow()

    fun setSimulateExtractorFailure(value: Boolean) {
        sp.edit { putBoolean(KEY_SIMULATE_FAILURE, value) }
        _simulateFailure.value = value
    }

    private val _appUpdateAutoCheck = state { sp.getBoolean(KEY_APP_UPDATE_AUTO, true) }
    /** Check GitHub Releases for a newer Tokkie on launch (at most once a day). */
    val appUpdateAutoCheck: StateFlow<Boolean> = _appUpdateAutoCheck.asStateFlow()

    fun setAppUpdateAutoCheck(value: Boolean) {
        sp.edit { putBoolean(KEY_APP_UPDATE_AUTO, value) }
        _appUpdateAutoCheck.value = value
    }

    var appUpdateLastCheck: Long
        get() = sp.getLong(KEY_APP_UPDATE_LAST_CHECK, 0L)
        set(value) = sp.edit { putLong(KEY_APP_UPDATE_LAST_CHECK, value) }

    /** The release tag whose launch prompt was already shown, so it is offered only once. */
    var appUpdatePromptedTag: String?
        get() = sp.getString(KEY_APP_UPDATE_PROMPTED, null)
        set(value) = sp.edit { putString(KEY_APP_UPDATE_PROMPTED, value) }

    private val _githubToken = state { sp.getString(KEY_GITHUB_TOKEN, null)?.takeIf { it.isNotBlank() } }
    /** Read-only GitHub token, only needed when the update repository is private. */
    val githubToken: StateFlow<String?> = _githubToken.asStateFlow()

    fun setGithubToken(value: String?) {
        val v = value?.trim()?.takeIf { it.isNotEmpty() }
        sp.edit { if (v == null) remove(KEY_GITHUB_TOKEN) else putString(KEY_GITHUB_TOKEN, v) }
        _githubToken.value = v
    }

    private val _crossfadeMs = state { sp.getInt(KEY_CROSSFADE, 0) }
    /** Overlap between tracks, ms (0 = off). */
    val crossfadeMs: StateFlow<Int> = _crossfadeMs.asStateFlow()

    fun setCrossfadeMs(value: Int) {
        val v = value.coerceIn(0, 12_000)
        sp.edit { putInt(KEY_CROSSFADE, v) }
        _crossfadeMs.value = v
    }

    private val _speed = state { sp.getFloat(KEY_SPEED, 1f) }
    val playbackSpeed: StateFlow<Float> = _speed.asStateFlow()

    fun setPlaybackSpeed(value: Float) {
        val v = value.coerceIn(0.5f, 2f)
        sp.edit { putFloat(KEY_SPEED, v) }
        _speed.value = v
    }

    private val _skipSilence = state { sp.getBoolean(KEY_SKIP_SILENCE, false) }
    val skipSilence: StateFlow<Boolean> = _skipSilence.asStateFlow()

    fun setSkipSilence(value: Boolean) {
        sp.edit { putBoolean(KEY_SKIP_SILENCE, value) }
        _skipSilence.value = value
    }

    private val _eqPreset = state { sp.getInt(KEY_EQ_PRESET, -1) }
    /** Equalizer preset index from the device's equalizer, or -1 for off. */
    val eqPreset: StateFlow<Int> = _eqPreset.asStateFlow()

    fun setEqPreset(value: Int) {
        sp.edit { putInt(KEY_EQ_PRESET, value) }
        _eqPreset.value = value
    }

    private val _bassBoost = state { sp.getInt(KEY_BASS, 0) }
    /** Bass boost strength 0..1000. */
    val bassBoost: StateFlow<Int> = _bassBoost.asStateFlow()

    fun setBassBoost(value: Int) {
        val v = value.coerceIn(0, 1000)
        sp.edit { putInt(KEY_BASS, v) }
        _bassBoost.value = v
    }

    private val _gameOffset = state { sp.getInt(KEY_GAME_OFFSET, 0) }
    /** Audio sync for games, ms: positive when sound reaches the ears late (Bluetooth). */
    val gameOffsetMs: StateFlow<Int> = _gameOffset.asStateFlow()

    fun setGameOffsetMs(value: Int) {
        val v = value.coerceIn(-300, 400)
        sp.edit { putInt(KEY_GAME_OFFSET, v) }
        _gameOffset.value = v
    }

    private val _gameSteady60 = state { sp.getBoolean(KEY_GAME_STEADY60, true) }
    /** Games run at a steady 60 fps even on 90/120 Hz screens: half the work, fewer dropped frames. */
    val gameSteady60: StateFlow<Boolean> = _gameSteady60.asStateFlow()

    fun setGameSteady60(on: Boolean) {
        sp.edit { putBoolean(KEY_GAME_STEADY60, on) }
        _gameSteady60.value = on
    }

    private val _gameShowFps = state { sp.getBoolean(KEY_GAME_FPS, false) }
    /** Draws the frame rate and the slowest recent frame in a corner of the track games. */
    val gameShowFps: StateFlow<Boolean> = _gameShowFps.asStateFlow()

    fun setGameShowFps(on: Boolean) {
        sp.edit { putBoolean(KEY_GAME_FPS, on) }
        _gameShowFps.value = on
    }

    var ytDlpLastCheck: Long
        get() = sp.getLong(KEY_YTDLP_LAST_CHECK, 0L)
        set(value) = sp.edit { putLong(KEY_YTDLP_LAST_CHECK, value) }

    var ytDlpVersion: String?
        get() = sp.getString(KEY_YTDLP_VERSION, null)
        set(value) = sp.edit { putString(KEY_YTDLP_VERSION, value) }

    var lastOfferedClip: String?
        get() = sp.getString(KEY_LAST_CLIP, null)
        set(value) = sp.edit { putString(KEY_LAST_CLIP, value) }

    var askedNotificationPermission: Boolean
        get() = sp.getBoolean(KEY_ASKED_NOTIF, false)
        set(value) = sp.edit { putBoolean(KEY_ASKED_NOTIF, value) }

    // --- playback queue persistence (written by the playback service) ---

    var savedQueue: List<Long>
        get() =
            sp.getString(KEY_QUEUE, "").orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
        set(value) = sp.edit { putString(KEY_QUEUE, value.joinToString(",")) }

    var savedQueueIndex: Int
        get() = sp.getInt(KEY_QUEUE_INDEX, 0)
        set(value) = sp.edit { putInt(KEY_QUEUE_INDEX, value) }

    var savedPositionMs: Long
        get() = sp.getLong(KEY_QUEUE_POSITION, 0L)
        set(value) = sp.edit { putLong(KEY_QUEUE_POSITION, value) }

    var savedShuffle: Boolean
        get() = sp.getBoolean(KEY_SHUFFLE, false)
        set(value) = sp.edit { putBoolean(KEY_SHUFFLE, value) }

    var savedRepeatMode: Int
        get() = sp.getInt(KEY_REPEAT, 0)
        set(value) = sp.edit { putInt(KEY_REPEAT, value) }

    private inline fun <reified E : Enum<E>> enumOr(key: String, default: E): E =
        sp.getString(key, null)?.let { name -> runCatching { enumValueOf<E>(name) }.getOrNull() } ?: default

    private fun <E : Enum<E>> putEnum(key: String, value: E, flow: MutableStateFlow<E>) {
        sp.edit { putString(key, value.name) }
        flow.value = value
    }

    private companion object {
        const val KEY_FORMAT = "audio_format"
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
        const val KEY_CHANNEL = "ytdlp_channel"
        const val KEY_SORT = "library_sort"
        const val KEY_TARGET_PLAYLIST = "target_playlist"
        const val KEY_SIMULATE_FAILURE = "simulate_extractor_failure"
        const val KEY_YTDLP_LAST_CHECK = "ytdlp_last_check"
        const val KEY_YTDLP_VERSION = "ytdlp_version"
        const val KEY_LAST_CLIP = "last_offered_clip"
        const val KEY_ASKED_NOTIF = "asked_notification_permission"
        const val KEY_QUEUE = "queue_ids"
        const val KEY_QUEUE_INDEX = "queue_index"
        const val KEY_QUEUE_POSITION = "queue_position"
        const val KEY_SHUFFLE = "queue_shuffle"
        const val KEY_REPEAT = "queue_repeat"
        const val KEY_GAME_OFFSET = "game_offset_ms"
        const val KEY_GAME_STEADY60 = "game_steady60"
        const val KEY_GAME_FPS = "game_show_fps"
        const val KEY_CROSSFADE = "crossfade_ms"
        const val KEY_SPEED = "playback_speed"
        const val KEY_SKIP_SILENCE = "skip_silence"
        const val KEY_EQ_PRESET = "eq_preset"
        const val KEY_BASS = "bass_boost"
        const val KEY_GITHUB_TOKEN = "github_token"
        const val KEY_APP_UPDATE_AUTO = "app_update_auto_check"
        const val KEY_APP_UPDATE_LAST_CHECK = "app_update_last_check"
        const val KEY_APP_UPDATE_PROMPTED = "app_update_prompted_tag"
    }
}
