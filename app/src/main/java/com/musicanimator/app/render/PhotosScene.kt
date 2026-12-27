package com.musicanimator.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min

/** Foto pronta a desenhar; [backdrop] é uma miniatura que, ampliada, serve de fundo desfocado. */
class Photo(val image: Bitmap, val backdrop: Bitmap)

interface PhotoProvider {
    /** Devolve a próxima foto se já estiver carregada, ou null. Nunca bloqueia. */
    fun poll(): Photo?
}

/**
 * Sequência de fotos. O som só decide quando a foto troca (se for esse o intervalo escolhido) e
 * move as barras: as fotos ficam paradas ou com um zoom lento e contínuo, nunca abanam.
 */
class PhotosScene(private val photos: PhotoProvider, var settings: PhotoSettings) : Scene {
    /** Uma foto no ecrã. Guarda as opções com que entrou, para não saltar se mudarem a meio. */
    private class Slide(val photo: Photo, val effect: PhotoEffect, val transition: Float, val seconds: Float) {
        var age = 0f

        val zoom: Float
            get() {
                val progress = min(1f, age / seconds)
                return when (effect) {
                    PhotoEffect.ZOOM_IN -> 1 + ZOOM * progress
                    PhotoEffect.ZOOM_OUT -> 1 + ZOOM * (1 - progress)
                    else -> 1f
                }
            }
    }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()

    private var current: Slide? = null
    private var previous: Slide? = null
    private var count = 0

    /** Esquece as fotos no ecrã, para a nova seleção aparecer de imediato. */
    fun reset() {
        current = null
        previous = null
    }

    override fun draw(canvas: Canvas, s: RenderState) {
        current?.let { it.age += s.dt }
        previous?.let { it.age += s.dt }
        if (isDue(s)) photos.poll()?.let(::show)

        current?.let { slide ->
            val progress = min(1f, slide.age / slide.transition)
            if (progress == 1f) previous = null
            if (slide.effect == PhotoEffect.FADE) {
                // A foto antiga apaga-se por completo antes de a nova aparecer.
                val old = previous
                if (old != null && progress < 0.5f) drawSlide(canvas, s, old, 1 - 2 * progress)
                else drawSlide(canvas, s, slide, if (old != null) 2 * progress - 1 else progress)
            } else {
                previous?.let { drawSlide(canvas, s, it, 1f) }
                drawSlide(canvas, s, slide, progress)
            }
        }
        if (settings.bars) drawBars(canvas, s)
    }

    private fun isDue(s: RenderState): Boolean {
        val age = current?.age ?: return true
        val seconds = settings.interval.seconds
        return if (seconds != null) age >= seconds
        else age >= BEAT_MAX_SECONDS || (s.beat && age >= BEAT_MIN_SECONDS)
    }

    private fun show(photo: Photo) {
        val effect = when (settings.effect) {
            PhotoEffect.ZOOM_BOTH -> if (count % 2 == 0) PhotoEffect.ZOOM_IN else PhotoEffect.ZOOM_OUT
            PhotoEffect.RANDOM -> RANDOM_EFFECTS.random()
            else -> settings.effect
        }
        count++
        previous = current
        // O zoom dura até a foto seguinte a tapar por completo.
        val shown = settings.interval.seconds ?: BEAT_MAX_SECONDS
        val transition = settings.transition.seconds
        current = Slide(photo, effect, transition, shown + transition)
    }

    private fun drawSlide(canvas: Canvas, s: RenderState, slide: Slide, alpha: Float) {
        if (alpha <= 0) return
        // Numa camada, a foto e o fundo desvanecem como uma imagem só.
        val layer = alpha < 1
        if (layer) canvas.saveLayerAlpha(0f, 0f, s.width, s.height, (alpha * 255).toInt())

        val image = slide.photo.image
        val backdrop = slide.photo.backdrop
        val fit = min(s.width / image.width, s.height / image.height)
        val cover = max(s.width / image.width, s.height / image.height)
        val crop = cover / fit <= MAX_CROP
        if (!crop) {
            place(canvas, s, backdrop, max(s.width / backdrop.width, s.height / backdrop.height) * 1.1f)
            canvas.drawColor(Color.argb(110, 0, 0, 0))
        }
        place(canvas, s, image, (if (crop) cover else fit) * slide.zoom)

        if (layer) canvas.restore()
    }

    /** Desenha a imagem centrada no ecrã. */
    private fun place(canvas: Canvas, s: RenderState, bitmap: Bitmap, scale: Float) {
        matrix.setTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
        matrix.postScale(scale, scale)
        matrix.postTranslate(s.width / 2, s.height / 2)
        canvas.drawBitmap(bitmap, matrix, paint)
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
        const val BEAT_MIN_SECONDS = 3f
        const val BEAT_MAX_SECONDS = 9f
        const val MAX_CROP = 1.6f
        const val ZOOM = 0.18f
        val RANDOM_EFFECTS =
            listOf(PhotoEffect.FADE, PhotoEffect.DISSOLVE, PhotoEffect.ZOOM_IN, PhotoEffect.ZOOM_OUT)
    }
}
