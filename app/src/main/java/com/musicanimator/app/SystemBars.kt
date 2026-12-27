package com.musicanimator.app

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets

/** Estende a janela por baixo das barras do sistema e afasta delas o conteúdo de [content]. */
fun drawBehindSystemBars(window: Window, content: View) {
    if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
    content.setOnApplyWindowInsetsListener { view, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(i.left, i.top, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            view.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
            )
        }
        insets
    }
}
