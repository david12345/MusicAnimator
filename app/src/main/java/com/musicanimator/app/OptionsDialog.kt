package com.musicanimator.app

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Painel de opções em baixo do ecrã. Cada escolha aplica-se logo, com a animação à vista por trás. */
class OptionsDialog(context: Context) : Dialog(context) {
    private val rows: LinearLayout

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(R.layout.options)
        rows = findViewById(R.id.option_rows)
        window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        findViewById<Button>(R.id.close_options).setOnClickListener { dismiss() }
    }

    /** Junta uma linha com um botão por opção; só uma fica selecionada. */
    fun <T> row(title: Int, options: List<T>, selected: T, label: (T) -> Int, onChoose: (T) -> Unit): OptionsDialog {
        val row = layoutInflater.inflate(R.layout.option_row, rows, false)
        row.findViewById<TextView>(R.id.option_title).setText(title)
        val layout = row.findViewById<LinearLayout>(R.id.option_chips)
        val chips = options.map { layoutInflater.inflate(R.layout.chip, layout, false) as Button }
        options.forEachIndexed { i, option ->
            chips[i].setText(label(option))
            chips[i].isSelected = option == selected
            chips[i].setOnClickListener {
                chips.forEach { it.isSelected = it === chips[i] }
                onChoose(option)
            }
            layout.addView(chips[i])
        }
        rows.addView(row)
        return this
    }
}
