package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * How the player behaves, remembered on the phone. The engine value is what the Playback section in
 * Settings writes; "auto" means the built-in engine first and the second one only if it fails.
 */
class PlayerSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_player_playback", Context.MODE_PRIVATE)

    var engine: String
        get() = prefs.getString(KEY_ENGINE, ENGINE_AUTO) ?: ENGINE_AUTO
        set(value) = prefs.edit().putString(KEY_ENGINE, value).apply()

    var autoPlayNext: Boolean
        get() = prefs.getBoolean(KEY_AUTOPLAY_NEXT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTOPLAY_NEXT, value).apply()

    var pictureInPicture: Boolean
        get() = prefs.getBoolean(KEY_PIP, true)
        set(value) = prefs.edit().putBoolean(KEY_PIP, value).apply()

    /** Keep the player in landscape. It used to be a second fullscreen button; it is a choice. */
    var orientationLock: Boolean
        get() = prefs.getBoolean(KEY_ORIENTATION_LOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_ORIENTATION_LOCK, value).apply()

    var seekSeconds: Int
        get() = prefs.getInt(KEY_SEEK, 15)
        set(value) = prefs.edit().putInt(KEY_SEEK, value).apply()

    var audioPassthrough: Boolean
        get() = prefs.getBoolean(KEY_PASSTHROUGH, false)
        set(value) = prefs.edit().putBoolean(KEY_PASSTHROUGH, value).apply()

    var hardwareDecoding: Boolean
        get() = prefs.getBoolean(KEY_HARDWARE, true)
        set(value) = prefs.edit().putBoolean(KEY_HARDWARE, value).apply()

    var ssaSubtitles: Boolean
        get() = prefs.getBoolean(KEY_SSA, true)
        set(value) = prefs.edit().putBoolean(KEY_SSA, value).apply()

    /** The hero on the home screens rotates through a few titles; this turns that motion off. */
    /** The unlock hint is shown the first time he ever locks the player, then never again. */
    var lockHintSeen: Boolean
        get() = prefs.getBoolean(KEY_LOCK_HINT, false)
        set(value) = prefs.edit().putBoolean(KEY_LOCK_HINT, value).apply()

    var heroMotion: Boolean
        get() = prefs.getBoolean(KEY_HERO_MOTION, true)
        set(value) = prefs.edit().putBoolean(KEY_HERO_MOTION, value).apply()

    companion object {
        const val KEY_HERO_MOTION = "hero_motion"
        const val KEY_LOCK_HINT = "lock_hint_seen"
        const val ENGINE_AUTO = "auto"
        const val ENGINE_EXO = "exo"
        const val ENGINE_MPV = "mpv"

        private const val KEY_ENGINE = "engine"
        private const val KEY_AUTOPLAY_NEXT = "auto_play_next"
        private const val KEY_PIP = "pip"
        private const val KEY_SEEK = "seek_seconds"
        private const val KEY_PASSTHROUGH = "passthrough"
        private const val KEY_HARDWARE = "hardware"
        private const val KEY_SSA = "ssa"
        private const val KEY_ORIENTATION_LOCK = "orientation_lock"
    }
}
