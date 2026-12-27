package com.musicanimator.app.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import com.musicanimator.app.R
import com.musicanimator.app.audio.AudioEngine
import org.json.JSONObject

/** Os dois visualizadores do Winamp; cada um é uma página em assets. */
enum class WinampPage(val folder: String, val label: Int) {
    MILKDROP("milkdrop", R.string.scene_milkdrop),
    AVS("avs", R.string.scene_avs),
}

/**
 * Presets do Winamp desenhados num WebView: o MilkDrop pelo Butterchurn (WebGL 2) e o AVS
 * por um motor próprio (assets/avs/avs.js).
 * Começa pelo efeito [start], ou por um ao acaso se for vazio.
 * Só carrega ficheiros incluídos na app; a app nem sequer tem permissão de Internet.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class WinampView(
    context: Context,
    val page: WinampPage,
    options: WinampSettings,
    private val start: String,
    private val onPreset: (String) -> Unit,
    private val onFailure: () -> Unit,
) : WebView(context) {
    /** O JavaScript volta a ler as opções sempre que mudam. */
    @Volatile
    var options: WinampSettings = options
        set(value) {
            field = value
            evaluateJavascript("window.configure && configure()", null)
        }

    init {
        setBackgroundColor(Color.BLACK)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        settings.javaScriptEnabled = true
        addJavascriptInterface(Bridge(), "Android")
        webViewClient = object : WebViewClient() {
            // Sem isto, uma falha da GPU no processo do WebView fecharia a app inteira.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                onFailure()
                return true
            }
        }
        loadUrl("file:///android_asset/${page.folder}/index.html")
    }

    fun nextPreset() = evaluateJavascript("nextPreset()", null)

    fun showPreset(name: String) = evaluateJavascript("showPreset(${JSONObject.quote(name)})", null)

    fun dispose() {
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }

    /** Chamada pelo JavaScript numa thread própria do WebView. */
    private inner class Bridge {
        /** As 1024 amostras de 8 bits mais recentes, uma por carácter. */
        @JavascriptInterface
        fun samples(): String = String(AudioEngine.frame.pcm, Charsets.ISO_8859_1)

        @JavascriptInterface
        fun beats(): Int = AudioEngine.frame.beats

        @JavascriptInterface
        fun start(): String = start

        @JavascriptInterface
        fun settings(): String = options.toJson()

        @JavascriptInterface
        fun onPreset(name: String) {
            post { if (parent != null) onPreset.invoke(name) }
        }

        @JavascriptInterface
        fun onError(@Suppress("UNUSED_PARAMETER") message: String) {
            post { if (parent != null) onFailure() }
        }
    }
}
