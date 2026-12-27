package com.musicanimator.app.render

import android.content.SharedPreferences
import com.musicanimator.app.R

/** Como aparece e se move cada foto. */
enum class PhotoEffect(val label: Int) {
    FADE(R.string.effect_fade),
    DISSOLVE(R.string.effect_dissolve),
    ZOOM_IN(R.string.effect_zoom_in),
    ZOOM_OUT(R.string.effect_zoom_out),
    ZOOM_BOTH(R.string.effect_zoom_both),
    RANDOM(R.string.effect_random),
}

/** Quando troca a foto; sem [seconds], troca na batida. */
enum class PhotoInterval(val label: Int, val seconds: Float?) {
    BEAT(R.string.interval_beat, null),
    S5(R.string.interval_5, 5f),
    S10(R.string.interval_10, 10f),
    S20(R.string.interval_20, 20f),
    S60(R.string.interval_60, 60f),
}

enum class PhotoTransition(val label: Int, val seconds: Float) {
    FAST(R.string.transition_fast, 0.6f),
    MEDIUM(R.string.transition_medium, 1.2f),
    SLOW(R.string.transition_slow, 2.5f),
}

data class PhotoSettings(
    val effect: PhotoEffect = PhotoEffect.FADE,
    val interval: PhotoInterval = PhotoInterval.BEAT,
    val transition: PhotoTransition = PhotoTransition.MEDIUM,
    val bars: Boolean = true,
) {
    fun save(prefs: SharedPreferences) = prefs.edit()
        .putString(EFFECT, effect.name)
        .putString(INTERVAL, interval.name)
        .putString(TRANSITION, transition.name)
        .putBoolean(BARS, bars)
        .apply()

    companion object {
        private const val EFFECT = "photo_effect"
        private const val INTERVAL = "photo_interval"
        private const val TRANSITION = "photo_transition"
        private const val BARS = "photo_bars"

        fun load(prefs: SharedPreferences) = PhotoSettings(
            prefs.option(EFFECT, PhotoEffect.FADE),
            prefs.option(INTERVAL, PhotoInterval.BEAT),
            prefs.option(TRANSITION, PhotoTransition.MEDIUM),
            prefs.getBoolean(BARS, true),
        )

        private inline fun <reified T : Enum<T>> SharedPreferences.option(key: String, default: T): T =
            enumValues<T>().find { it.name == getString(key, null) } ?: default
    }
}
