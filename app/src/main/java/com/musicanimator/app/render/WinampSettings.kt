package com.musicanimator.app.render

import android.content.SharedPreferences
import com.musicanimator.app.R
import org.json.JSONObject

/** Que efeito vem a seguir. */
enum class PresetMode(val label: Int) {
    RANDOM(R.string.mode_random),
    ORDER(R.string.mode_order),
    FIXED(R.string.mode_fixed),
}

/** Quando muda o efeito; com 0 segundos, muda na batida. */
enum class PresetInterval(val label: Int, val seconds: Int) {
    BEAT(R.string.interval_beat, 0),
    S10(R.string.interval_10, 10),
    S30(R.string.interval_30, 30),
    S60(R.string.interval_60, 60),
    S120(R.string.interval_120, 120),
    S300(R.string.interval_300, 300),
}

/** Mistura entre dois efeitos. Só o MilkDrop a sabe fazer. */
enum class PresetBlend(val label: Int, val seconds: Double) {
    CUT(R.string.blend_cut, 0.0),
    SOFT(R.string.blend_soft, 2.7),
    LONG(R.string.blend_long, 6.0),
}

/** Opções de um visualizador do Winamp; cada página tem as suas. */
data class WinampSettings(
    val mode: PresetMode = PresetMode.RANDOM,
    val interval: PresetInterval = PresetInterval.BEAT,
    val blend: PresetBlend = PresetBlend.SOFT,
) {
    /** Formato lido por assets/common/sequence.js. */
    fun toJson(): String = JSONObject()
        .put("mode", mode.name)
        .put("seconds", interval.seconds)
        .put("blend", blend.seconds)
        .toString()

    fun save(prefs: SharedPreferences, page: WinampPage) = prefs.edit()
        .putString(MODE + page.folder, mode.name)
        .putString(INTERVAL + page.folder, interval.name)
        .putString(BLEND + page.folder, blend.name)
        .apply()

    companion object {
        private const val MODE = "preset_mode_"
        private const val INTERVAL = "preset_interval_"
        private const val BLEND = "preset_blend_"

        /** [defaultMode] serve para quem ainda não escolheu nenhum modo. */
        fun load(prefs: SharedPreferences, page: WinampPage, defaultMode: PresetMode) = WinampSettings(
            prefs.option(MODE + page.folder, defaultMode),
            prefs.option(INTERVAL + page.folder, PresetInterval.BEAT),
            prefs.option(BLEND + page.folder, PresetBlend.SOFT),
        )
    }
}

/** Lê uma opção guardada pelo nome. */
inline fun <reified T : Enum<T>> SharedPreferences.option(key: String, default: T): T =
    enumValues<T>().find { it.name == getString(key, null) } ?: default
