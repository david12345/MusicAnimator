package com.musicanimator.app.render

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.musicanimator.app.audio.AudioFrame
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TAU = (2 * PI).toFloat()

/** Espetro em círculo, com um núcleo que pulsa nos graves. */
class RadialScene : Scene {
    private val glow = Glow()
    private val spoke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    override fun draw(canvas: Canvas, s: RenderState) {
        val cx = s.width / 2
        val cy = s.height / 2
        val bands = s.frame.bands
        val inner = s.unit * (0.19f + 0.035f * s.frame.bass + 0.025f * s.pulse)
        val reach = s.unit * 0.25f

        glow.draw(canvas, cx, cy, s.unit * (0.5f + 0.3f * s.frame.bass), s.color(0f, 0.25f + 0.3f * s.pulse))

        // Espelhado: graves em baixo, agudos em cima, simétrico nos dois lados.
        val spokes = bands.size * 2
        spoke.strokeWidth = TAU * inner / spokes * 0.55f
        val turn = 0.12f * sin(s.time * 0.3f)
        for (i in 0 until spokes) {
            val band = if (i < bands.size) i else spokes - 1 - i
            val angle = TAU / 4 + turn + TAU * (i + 0.5f) / spokes
            val outer = inner + s.unit * 0.012f + reach * bands[band]
            spoke.color = s.color(band * 3.2f, 0.55f + 0.45f * bands[band])
            canvas.drawLine(
                cx + cos(angle) * inner, cy + sin(angle) * inner,
                cx + cos(angle) * outer, cy + sin(angle) * outer, spoke,
            )
        }

        val wave = s.frame.wave
        path.rewind()
        for (i in wave.indices) {
            // Atenua junto da junção para o anel fechar sem degrau.
            val fade = min(1f, min(i, wave.size - i) / 24f)
            val r = inner * (0.78f + 0.16f * wave[i] * fade)
            val angle = TAU * i / wave.size - TAU / 4
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        ring.strokeWidth = s.unit * 0.005f
        ring.color = s.color(180f, 0.9f, 0.35f)
        canvas.drawPath(path, ring)
    }
}

/** Barras do espetro com marcadores de pico e reflexo. */
class BarsScene : Scene {
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val peaks = FloatArray(AudioFrame.BANDS)

    override fun draw(canvas: Canvas, s: RenderState) {
        val bands = s.frame.bands
        val portrait = s.height > s.width
        val count = if (portrait) bands.size / 2 else bands.size
        val slot = s.width * 0.92f / count
        val left = s.width * 0.04f
        val base = s.height * 0.62f
        val top = s.height * 0.42f * (1 + 0.08f * s.pulse)
        val w = slot * 0.68f
        val r = w * 0.3f

        for (i in 0 until count) {
            val v = if (portrait) max(bands[2 * i], bands[2 * i + 1]) else bands[i]
            peaks[i] = max(v, peaks[i] - 0.45f * s.dt)
            val x = left + i * slot + (slot - w) / 2
            val h = max(w * 0.3f, v * top)
            val hue = 150f * i / count

            bar.color = s.color(hue, 0.65f + 0.35f * v)
            canvas.drawRoundRect(x, base - h, x + w, base, r, r, bar)
            bar.color = s.color(hue, 0.16f)
            canvas.drawRoundRect(x, base + w * 0.3f, x + w, base + w * 0.3f + h * 0.45f, r, r, bar)
            bar.color = s.color(hue, 0.9f, 0.25f)
            val y = base - max(h, peaks[i] * top) - w * 0.4f
            canvas.drawRoundRect(x, y - w * 0.18f, x + w, y, r, r, bar)
        }
    }
}

/** Fitas sobrepostas que seguem a forma de onda. */
class WaveScene : Scene {
    private val glow = Glow()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        blendMode = BlendMode.PLUS
    }
    private val path = Path()
    private val smooth = FloatArray(POINTS)

    override fun draw(canvas: Canvas, s: RenderState) {
        val wave = s.frame.wave
        val cy = s.height / 2
        val follow = min(1f, s.dt * 18f)
        for (i in 0 until POINTS) {
            val at = i * (wave.size - 4) / (POINTS - 1)
            val target = (wave[at] + wave[at + 1] + wave[at + 2] + wave[at + 3]) / 4
            smooth[i] += (target - smooth[i]) * follow
        }

        glow.draw(canvas, s.width / 2, cy, s.unit * (0.55f + 0.3f * s.pulse), s.color(0f, 0.12f + 0.3f * s.frame.bass))

        val energy = floatArrayOf(s.frame.bass, s.frame.mid, s.frame.treble)
        for (layer in 0 until LAYERS) {
            val e = energy[layer % 3]
            val spread = layer / (LAYERS - 1f) * 2 - 1
            path.rewind()
            for (i in 0 until POINTS) {
                val t = i / (POINTS - 1f)
                val envelope = sin(t * PI.toFloat())
                val swell = sin(t * TAU * (1 + layer * 0.35f) + s.time * (0.8f + layer * 0.22f))
                val y = cy + envelope * s.height *
                    (0.2f * smooth[i] * (1 - 0.35f * spread) + swell * (0.012f + 0.08f * e))
                if (i == 0) path.moveTo(0f, y) else path.lineTo(t * s.width, y)
            }
            val color = layer * 32f
            line.strokeWidth = s.unit * (0.018f + 0.02f * e)
            line.color = s.color(color, 0.16f)
            canvas.drawPath(path, line)
            line.strokeWidth = s.unit * 0.005f
            line.color = s.color(color, 0.85f)
            canvas.drawPath(path, line)
        }
    }

    private companion object {
        const val POINTS = 96
        const val LAYERS = 6
    }
}

/** Voo por um campo de partículas; cada batida lança uma explosão. */
class ParticlesScene : Scene {
    private val glow = Glow()
    private val random = Random(7)
    private val x = FloatArray(MAX)
    private val y = FloatArray(MAX)
    private val vx = FloatArray(MAX)
    private val vy = FloatArray(MAX)
    private val life = FloatArray(MAX)
    private val hue = FloatArray(MAX)
    private var next = 0
    private var pending = 0f

    override fun draw(canvas: Canvas, s: RenderState) {
        val cx = s.width / 2
        val cy = s.height / 2
        val f = s.frame

        pending += s.dt * (14 + 70 * f.mid)
        while (pending >= 1) {
            pending--
            spawn(0.12f + 0.25f * random.nextFloat())
        }
        if (s.beat) repeat(46) { spawn(0.45f + 0.35f * random.nextFloat()) }

        val rush = s.dt * (0.6f + 1.5f * f.bass)
        val swirl = s.dt * (0.15f + 0.7f * f.treble)
        val reach = sqrt(cx * cx + cy * cy)
        for (i in 0 until MAX) {
            if (life[i] <= 0) continue
            life[i] -= s.dt * 0.42f
            x[i] += vx[i] * rush - y[i] * swirl
            y[i] += vy[i] * rush + x[i] * swirl
            val distance = min(1f, sqrt(x[i] * x[i] + y[i] * y[i]))
            val radius = s.unit * (0.008f + 0.035f * distance) * (1 + 0.7f * s.pulse)
            val alpha = min(1f, life[i] * 2)
            val px = cx + x[i] * reach
            val py = cy + y[i] * reach
            glow.draw(canvas, px, py, radius, s.color(hue[i], alpha))
            glow.draw(canvas, px, py, radius * 0.35f, s.color(hue[i], alpha, 0.1f))
        }

        glow.draw(canvas, cx, cy, s.unit * (0.12f + 0.2f * f.bass + 0.12f * s.pulse), s.color(0f, 0.8f))
        glow.draw(canvas, cx, cy, s.unit * (0.05f + 0.06f * f.bass), s.color(0f, 0.9f, 0.15f))
    }

    private fun spawn(speed: Float) {
        val angle = random.nextFloat() * TAU
        x[next] = cos(angle) * 0.03f
        y[next] = sin(angle) * 0.03f
        vx[next] = cos(angle) * speed
        vy[next] = sin(angle) * speed
        life[next] = 1f
        hue[next] = random.nextFloat() * 110f
        next = (next + 1) % MAX
    }

    private companion object {
        const val MAX = 420
    }
}
