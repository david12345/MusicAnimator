package com.musicanimator.app.render

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.musicanimator.app.audio.AudioFrame

/** Tudo o que uma cena precisa para desenhar um fotograma. */
class RenderState {
    var width = 0f
    var height = 0f
    var dt = 0f
    var time = 0f
    var frame: AudioFrame = AudioFrame.EMPTY

    /** Verdadeiro só no fotograma em que chega uma batida. */
    var beat = false

    /** 1 na batida, a desvanecer até 0. */
    var pulse = 0f
    var hue = 0f

    val unit: Float get() = minOf(width, height)

    private val hsv = FloatArray(3)

    fun color(hueOffset: Float, alpha: Float = 1f, saturation: Float = 0.75f, value: Float = 1f): Int {
        hsv[0] = (hue + hueOffset).mod(360f)
        hsv[1] = saturation
        hsv[2] = value
        return Color.HSVToColor((alpha.coerceIn(0f, 1f) * 255).toInt(), hsv)
    }
}

interface Scene {
    fun draw(canvas: Canvas, s: RenderState)
}

/** Mancha de luz pré-desenhada; em ALPHA_8 toma a cor do Paint. */
class Glow {
    private val sprite = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ALPHA_8).also {
        val r = SIZE / 2f
        val paint = Paint().apply {
            shader = RadialGradient(
                r, r, r,
                intArrayOf(Color.WHITE, 0x59FFFFFF, Color.TRANSPARENT),
                floatArrayOf(0f, 0.4f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(it).drawCircle(r, r, r, paint)
    }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.PLUS }
    private val dst = RectF()

    fun draw(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.color = color
        dst.set(x - radius, y - radius, x + radius, y + radius)
        canvas.drawBitmap(sprite, null, dst, paint)
    }

    private companion object {
        const val SIZE = 128
    }
}
