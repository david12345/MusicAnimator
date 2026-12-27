package com.musicanimator.app.audio

import android.os.SystemClock
import android.util.Log

/** Corre uma fonte de áudio de cada vez e publica o último [AudioFrame]. */
object AudioEngine {
    enum class Status { STOPPED, RUNNING, FAILED }

    @Volatile
    var frame: AudioFrame = AudioFrame.EMPTY
        private set

    @Volatile
    private var session: Session? = null

    val status: Status get() = session?.status ?: Status.STOPPED
    val kind: SourceKind? get() = session?.kind

    /** Há quanto tempo só se ouve silêncio. */
    val silentForMs: Long
        get() = session?.let { SystemClock.elapsedRealtime() - it.lastSoundMs } ?: 0

    @Synchronized
    fun start(kind: SourceKind, open: () -> PcmSource) {
        val previous = session
        previous?.running = false
        session = Session(kind, open, previous).also { it.start() }
    }

    @Synchronized
    fun stop() {
        session?.running = false
        session = null
        frame = AudioFrame.EMPTY
    }

    private class Session(
        val kind: SourceKind,
        private val open: () -> PcmSource,
        private var previous: Thread?,
    ) : Thread("audio-$kind") {
        @Volatile var running = true
        @Volatile var status = Status.RUNNING
        @Volatile var lastSoundMs = SystemClock.elapsedRealtime()

        override fun run() {
            // A fonte anterior tem de largar o hardware antes de abrir a nova.
            previous?.join(1000)
            previous = null
            if (!running) return

            var source: PcmSource? = null
            try {
                source = open()
                val analyzer = AudioAnalyzer(source.sampleRate)
                val window = FloatArray(AudioAnalyzer.WINDOW)
                while (running) {
                    source.read(window)
                    val next = analyzer.process(window, System.nanoTime())
                    if (!next.silent) lastSoundMs = SystemClock.elapsedRealtime()
                    publish(this, next)
                }
            } catch (e: RuntimeException) {
                Log.w("AudioEngine", "Fonte $kind falhou", e)
                status = Status.FAILED
                publish(this, AudioFrame.EMPTY)
            } finally {
                source?.close()
            }
        }
    }

    @Synchronized
    private fun publish(from: Session, next: AudioFrame) {
        if (session === from) frame = next
    }
}
