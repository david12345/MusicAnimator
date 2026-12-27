package com.musicanimator.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjection
import android.os.SystemClock

enum class SourceKind { OUTPUT, PLAYBACK, MICROPHONE }

/** Fornece as amostras mais recentes. Usado sempre a partir da mesma thread. */
interface PcmSource {
    val sampleRate: Int

    /** Preenche [window] com o som mais recente e marca o ritmo do ciclo (cerca de 60 Hz). */
    fun read(window: FloatArray)

    fun close()
}

/**
 * Lê a mistura de saída do telemóvel (sessão 0). Funciona com a maioria das apps, mesmo as que
 * bloqueiam a captura de áudio, porque só recebe uma forma de onda de 8 bits para visualização.
 */
class OutputMixSource : PcmSource {
    private val visualizer = Visualizer(0)
    private val bytes: ByteArray

    override val sampleRate: Int

    init {
        try {
            visualizer.enabled = false
            visualizer.captureSize = Visualizer.getCaptureSizeRange()[1]
            visualizer.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            bytes = ByteArray(visualizer.captureSize)
            sampleRate = visualizer.samplingRate / 1000 // vem em mHz
            check(visualizer.setEnabled(true) == Visualizer.SUCCESS) { "Visualizer não arrancou" }
        } catch (e: RuntimeException) {
            visualizer.release()
            throw e
        }
    }

    override fun read(window: FloatArray) {
        SystemClock.sleep(FRAME_MS)
        check(visualizer.getWaveForm(bytes) == Visualizer.SUCCESS) { "Visualizer deixou de responder" }
        val n = minOf(window.size, bytes.size)
        window.fill(0f)
        for (i in 0 until n) window[i] = ((bytes[i].toInt() and 0xFF) - 128) / 128f
    }

    override fun close() = visualizer.release()
}

/** Lê de um AudioRecord: microfone ou captura do áudio das outras apps. */
class RecordSource private constructor(private val record: AudioRecord) : PcmSource {
    private val chunk = ShortArray(AudioAnalyzer.WINDOW)
    private var lastDataMs = SystemClock.elapsedRealtime()

    override val sampleRate: Int = record.sampleRate

    init {
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord não inicializou" }
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Gravação recusada" }
        } catch (e: RuntimeException) {
            record.release()
            throw e
        }
    }

    override fun read(window: FloatArray) {
        SystemClock.sleep(FRAME_MS)
        while (true) {
            val n = record.read(chunk, 0, chunk.size, AudioRecord.READ_NON_BLOCKING)
            check(n >= 0) { "Erro de leitura $n" }
            if (n == 0) break
            lastDataMs = SystemClock.elapsedRealtime()
            window.copyInto(window, 0, n, window.size)
            for (i in 0 until n) window[window.size - n + i] = chunk[i] / 32768f
        }
        // Sem dados novos, não deixar a última janela congelada no ecrã.
        if (SystemClock.elapsedRealtime() - lastDataMs > 250) window.fill(0f)
    }

    override fun close() = record.release()

    companion object {
        private const val RATE = 44100
        private const val BUFFER_BYTES = 16384

        private val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        @SuppressLint("MissingPermission") // a MainActivity confirma RECORD_AUDIO antes
        fun microphone() = RecordSource(
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION) // sem AGC
                .setAudioFormat(format)
                .setBufferSizeInBytes(BUFFER_BYTES)
                .build()
        )

        @SuppressLint("MissingPermission")
        fun playback(projection: MediaProjection) = RecordSource(
            AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(
                    AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build()
                )
                .setAudioFormat(format)
                .setBufferSizeInBytes(BUFFER_BYTES)
                .build()
        )
    }
}

private const val FRAME_MS = 15L
