package com.musicanimator.app.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import com.musicanimator.app.audio.AudioEngine
import com.musicanimator.app.audio.AudioFrame
import kotlin.math.exp

/** Desenha a cena atual a cada fotograma do ecrã, enquanto estiver [active]. */
class MusicView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val state = RenderState()
    private var lastNanos = 0L
    private var lastBeats = 0

    /** Sem cena, a vista fica transparente e deixa de se redesenhar. */
    var scene: Scene? = null
        set(value) {
            field = value
            lastNanos = 0
            postInvalidateOnAnimation()
        }

    var active = false
        set(value) {
            field = value
            lastNanos = 0
            if (value) postInvalidateOnAnimation()
        }

    override fun onDraw(canvas: Canvas) {
        if (scene == null) return
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 1 / 60f else ((now - lastNanos) / 1e9f).coerceAtMost(0.1f)
        lastNanos = now
        render(canvas, AudioEngine.frame, dt)
        if (active) postInvalidateOnAnimation()
    }

    private fun render(canvas: Canvas, frame: AudioFrame, dt: Float) {
        state.width = width.toFloat()
        state.height = height.toFloat()
        state.dt = dt
        state.time += dt
        state.frame = frame
        // O contador volta a zero quando muda a fonte; isso não é uma batida.
        state.beat = frame.beats > lastBeats
        lastBeats = frame.beats
        state.pulse = if (state.beat) 1f else state.pulse * exp(-dt / 0.16f)
        state.hue = (state.hue + dt * (8 + 30 * frame.mid) + if (state.beat) 9f else 0f).mod(360f)

        canvas.drawColor(Color.BLACK)
        scene?.draw(canvas, state)
    }
}
