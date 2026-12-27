package com.musicanimator.app.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** FFT radix-2 com janela de Hann. Não é thread-safe: reutiliza os buffers. */
class Fft(private val size: Int) {
    init {
        require(size >= 2 && size and (size - 1) == 0) { "size tem de ser potência de 2" }
    }

    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val cosT = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sinT = FloatArray(size / 2) { sin(2 * PI * it / size).toFloat() }
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }

    /** Escreve size/2 magnitudes em [out]; um seno de amplitude 1 dá cerca de 1. */
    fun magnitudes(samples: FloatArray, out: FloatArray) {
        val shift = Integer.numberOfLeadingZeros(size) + 1
        for (i in 0 until size) {
            re[Integer.reverse(i) ushr shift] = samples[i] * window[i]
        }
        im.fill(0f)

        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            for (start in 0 until size step len) {
                for (k in 0 until half) {
                    val c = cosT[k * step]
                    val s = sinT[k * step]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * c + im[b] * s
                    val ti = im[b] * c - re[b] * s
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
            }
            len *= 2
        }
        // 2/N pelo espetro unilateral, outro 2 pelo ganho médio da janela de Hann.
        for (i in 0 until size / 2) out[i] = hypot(re[i], im[i]) * 4f / size
    }
}
