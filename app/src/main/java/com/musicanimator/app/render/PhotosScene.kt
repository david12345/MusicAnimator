package com.musicanimator.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Foto pronta a desenhar; [backdrop] é uma miniatura que, ampliada, serve de fundo desfocado. */
class Photo(val image: Bitmap, val backdrop: Bitmap)

interface PhotoProvider {
    /** Devolve a próxima foto se já estiver carregada, ou null. Nunca bloqueia. */
    fun poll(): Photo?
}

/** Sequência de fotos: trocam em cima da batida e "respiram" com os graves. */
class PhotosScene(private val photos: PhotoProvider) : Scene {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()

    private var current: Photo? = null
    private var previous: Photo? = null
    private var shownFor = 0f
    private var count = 0
    private var bass = 0f

    /** Esquece as fotos no ecrã, para a nova seleção aparecer de imediato. */
    fun reset() {
        current = null
        previous = null
    }

    override fun draw(canvas: Canvas, s: RenderState) {
        shownFor += s.dt
        bass += (s.frame.bass - bass) * min(1f, s.dt * 10)

        val due = current == null || shownFor >= MAX_SECONDS || (s.beat && shownFor >= MIN_SECONDS)
        if (due) {
            photos.poll()?.let {
                previous = current
                current = it
                shownFor = 0f
                count++
            }
        }

        val fade = min(1f, shownFor / FADE_SECONDS)
        if (fade < 1) previous?.let { drawPhoto(canvas, s, it, 1f, count - 1, shownFor + MIN_SECONDS) }
        else previous = null
        current?.let { drawPhoto(canvas, s, it, fade, count, shownFor) }

        if (s.pulse > 0.02f) canvas.drawColor(s.color(0f, 0.16f * s.pulse, 0.5f))
        drawBars(canvas, s)
    }

    private fun drawPhoto(canvas: Canvas, s: RenderState, photo: Photo, alpha: Float, index: Int, age: Float) {
        val image = photo.image
        val fit = min(s.width / image.width, s.height / image.height)
        val cover = max(s.width / image.width, s.height / image.height)
        val crop = cover / fit <= MAX_CROP

        paint.alpha = (alpha * 255).toInt()
        if (!crop) {
            val back = max(s.width / photo.backdrop.width, s.height / photo.backdrop.height)
            place(s, photo.backdrop, back * (1.1f + 0.1f * bass), 0f, 0f, 0f)
            canvas.drawBitmap(photo.backdrop, matrix, paint)
            canvas.drawColor(Color.argb((alpha * 110).toInt(), 0, 0, 0))
        }

        // Aproximação lenta, alternando o sentido, mais o impulso da música.
        val direction = if (index % 2 == 0) 1f else -1f
        val scale = (if (crop) cover * 1.08f else fit) *
            (1 + 0.006f * age + 0.05f * bass + 0.035f * s.pulse + 0.12f * (1 - alpha))
        val drift = s.unit * 0.012f * direction * sin(age * 0.5f)
        place(s, image, scale, drift, 0f, direction * (0.4f * bass + 0.8f * s.pulse))
        canvas.drawBitmap(image, matrix, paint)
    }

    private fun place(s: RenderState, bitmap: Bitmap, scale: Float, dx: Float, dy: Float, degrees: Float) {
        matrix.setTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
        matrix.postScale(scale, scale)
        matrix.postRotate(degrees)
        matrix.postTranslate(s.width / 2 + dx, s.height / 2 + dy)
    }

    private fun drawBars(canvas: Canvas, s: RenderState) {
        val bands = s.frame.bands
        val slot = s.width / bands.size
        for (i in bands.indices) {
            bar.color = s.color(i * 3f, 0.35f + 0.5f * bands[i], 0.5f)
            val h = bands[i] * s.height * 0.12f
            canvas.drawRect(i * slot + slot * 0.15f, s.height - h, (i + 1) * slot - slot * 0.15f, s.height, bar)
        }
    }

    private companion object {
        const val MIN_SECONDS = 3f
        const val MAX_SECONDS = 9f
        const val FADE_SECONDS = 0.5f
        const val MAX_CROP = 1.6f
    }
}
