package com.musicanimator.app

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import com.musicanimator.app.render.PhotoEffect
import com.musicanimator.app.render.PhotoInterval
import com.musicanimator.app.render.PhotoSettings
import com.musicanimator.app.render.PhotoTransition

/** Opções das fotos. Cada escolha aplica-se logo, com a sequência à vista por trás. */
class PhotoSettingsDialog(
    context: Context,
    private var settings: PhotoSettings,
    private val onChange: (PhotoSettings) -> Unit,
) : Dialog(context) {

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(R.layout.photo_settings)
        window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        fill(R.id.effect_row, PhotoEffect.entries, settings.effect, { it.label }) { settings.copy(effect = it) }
        fill(R.id.interval_row, PhotoInterval.entries, settings.interval, { it.label }) { settings.copy(interval = it) }
        fill(R.id.transition_row, PhotoTransition.entries, settings.transition, { it.label }) {
            settings.copy(transition = it)
        }
        fill(R.id.bars_row, listOf(true, false), settings.bars, { if (it) R.string.bars_on else R.string.bars_off }) {
            settings.copy(bars = it)
        }
        findViewById<Button>(R.id.close_settings).setOnClickListener { dismiss() }
    }

    private fun <T> fill(row: Int, options: List<T>, selected: T, label: (T) -> Int, change: (T) -> PhotoSettings) {
        val layout = findViewById<LinearLayout>(row)
        val chips = options.map { layoutInflater.inflate(R.layout.chip, layout, false) as Button }
        options.forEachIndexed { i, option ->
            chips[i].setText(label(option))
            chips[i].isSelected = option == selected
            chips[i].setOnClickListener {
                chips.forEach { it.isSelected = it === chips[i] }
                settings = change(option)
                onChange(settings)
            }
            layout.addView(chips[i])
        }
    }
}
