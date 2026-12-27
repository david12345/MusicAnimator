package com.musicanimator.app.audio

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Fotografia imutável do som num instante. Todos os níveis estão entre 0 e 1. */
class AudioFrame(
    val bands: FloatArray,
    /** Forma de onda, entre -1 e 1. */
    val wave: FloatArray,
    /** Janela completa em 8 bits sem sinal (128 = silêncio), o formato do MilkDrop. */
    val pcm: ByteArray,
    val bass: Float,
    val mid: Float,
    val treble: Float,
    /** Total de batidas desde o início; se aumentou, houve batida nova. */
    val beats: Int,
    val silent: Boolean,
) {
    companion object {
        const val BANDS = 48
        const val WAVE_POINTS = 256
        val EMPTY = AudioFrame(FloatArray(BANDS), FloatArray(WAVE_POINTS), ByteArray(AudioAnalyzer.WINDOW) { 128.toByte() }, 0f, 0f, 0f, 0, true)
    }
}

/** Converte janelas de PCM em [AudioFrame]. Kotlin puro, sem dependências do Android. */
class AudioAnalyzer(private val sampleRate: Int) {
    private val fft = Fft(WINDOW)
    private val mags = FloatArray(WINDOW / 2)
    private val levels = FloatArray(AudioFrame.BANDS)
    private val edges = FloatArray(AudioFrame.BANDS + 1) {
        MIN_HZ * (MAX_HZ / MIN_HZ).pow(it / AudioFrame.BANDS.toFloat())
    }

    private var refDb = -20f
    private var lastNanos = 0L

    private var bassPeak = 0f
    private var bassEnv = 0f
    private var onsetMean = 0f
    private var onsetVar = 0f
    private var lastBeatNanos = 0L
    private var beats = 0

    fun process(samples: FloatArray, nowNanos: Long): AudioFrame {
        val dt = if (lastNanos == 0L) 1 / 60f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0.001f, 0.25f)
        lastNanos = nowNanos

        var sum = 0f
        for (s in samples) sum += s * s
        val silent = sqrt(sum / samples.size) < SILENCE_RMS

        fft.magnitudes(samples, mags)
        updateBands(silent, dt)
        detectBeat(silent, nowNanos, dt)

        val n = AudioFrame.WAVE_POINTS
        return AudioFrame(
            bands = levels.copyOf(),
            wave = FloatArray(n) { samples[it * samples.size / n].coerceIn(-1f, 1f) },
            pcm = ByteArray(samples.size) { (128 + samples[it] * 127).toInt().coerceIn(1, 255).toByte() },
            bass = average(40f, 160f),
            mid = average(300f, 2500f),
            treble = average(4000f, MAX_HZ),
            beats = beats,
            silent = silent,
        )
    }

    private fun updateBands(silent: Boolean, dt: Float) {
        val db = FloatArray(levels.size) { b ->
            // A música perde energia nos agudos; a inclinação equilibra o desenho.
            val centre = sqrt(edges[b] * edges[b + 1])
            20 * log10(magnitude(edges[b], edges[b + 1]) + 1e-6f) + 3f * log2(centre / 1000f)
        }
        // Ganho automático: sobe logo com o pico e desce devagar.
        refDb = max(max(db.max(), refDb - 4f * dt), MIN_REF_DB)

        for (b in levels.indices) {
            val target = if (silent) 0f else ((db[b] - refDb + RANGE_DB) / RANGE_DB).coerceIn(0f, 1f)
            val tau = if (target > levels[b]) 0.015f else 0.14f
            levels[b] += (target - levels[b]) * (1 - exp(-dt / tau))
        }
    }

    /** Batida = subida brusca dos graves, muito acima das subidas recentes. */
    private fun detectBeat(silent: Boolean, now: Long, dt: Float) {
        val raw = if (silent) 0f else magnitude(40f, 150f)
        bassPeak = max(raw, bassPeak * exp(-dt / 4f))
        val energy = if (bassPeak > 1e-3f) raw / bassPeak else 0f

        val onset = max(0f, energy - bassEnv)
        bassEnv += (energy - bassEnv) * (1 - exp(-dt / 0.1f))

        val threshold = onsetMean + 1.4f * sqrt(onsetVar)
        val rested = now - lastBeatNanos > MIN_BEAT_GAP_NANOS
        if (rested && onset > 0.18f && onset > threshold) {
            beats++
            lastBeatNanos = now
        }
        val k = 1 - exp(-dt / 1.5f)
        val d = onset - onsetMean
        onsetMean += d * k
        onsetVar += (d * d - onsetVar) * k
    }

    /** Pico entre duas frequências; interpola quando o intervalo cabe num só bin. */
    private fun magnitude(fromHz: Float, toHz: Float): Float {
        val perHz = WINDOW / sampleRate.toFloat()
        val lo = fromHz * perHz
        val hi = toHz * perHz
        val centre = ((lo + hi) / 2).coerceIn(0f, mags.size - 1.001f)
        val i = centre.toInt()
        var best = mags[i] + (mags[i + 1] - mags[i]) * (centre - i)
        for (bin in kotlin.math.ceil(lo).toInt()..minOf(hi.toInt(), mags.size - 1)) best = max(best, mags[bin])
        return best
    }

    private fun average(fromHz: Float, toHz: Float): Float {
        var sum = 0f
        var n = 0
        for (b in levels.indices) {
            if (edges[b + 1] > fromHz && edges[b] < toHz) {
                sum += levels[b]
                n++
            }
        }
        return if (n == 0) 0f else sum / n
    }

    companion object {
        /** 1024 amostras é o máximo que o Visualizer do Android entrega. */
        const val WINDOW = 1024
        private const val MIN_HZ = 40f
        private const val MAX_HZ = 16000f
        private const val RANGE_DB = 42f
        private const val MIN_REF_DB = -48f
        private const val SILENCE_RMS = 0.002f
        private const val MIN_BEAT_GAP_NANOS = 240_000_000L
    }
}
