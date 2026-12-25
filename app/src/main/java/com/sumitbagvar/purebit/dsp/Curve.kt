package com.sumitbagvar.purebit.dsp

import com.sumitbagvar.purebit.data.tr
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow

/** Which earphone the curve is meant for. Only the EW300 DSP has published measurements behind it. */
enum class Gear(private val hi: String, private val en: String) {
    EW300("Simgot EW300 DSP", "Simgot EW300 DSP"),
    ENCO("Oppo Enco", "Oppo Enco"),
    OTHER("कोई और", "Something else");

    val label get() = tr(hi, en)
}

enum class Style(private val hi: String, private val en: String, private val hintHi: String, private val hintEn: String) {
    FUN("मज़ेदार", "Fun", "गहरी धमक, सामने गायक, खुली खनक", "Deep punch, singer up front, open sparkle"),
    WARM("गर्म", "Warm", "भरी, नरम, थकान नहीं", "Full, soft, never tiring"),
    CLEAN("साफ़", "Pure", "संतुलित और निर्मल, हर साज़ अलग", "Balanced and clear, every instrument apart"),
    MINE("मेरी", "Mine", "आपके कान से चुनी हुई", "Chosen by your own ears");

    val label get() = tr(hi, en)
    val hint get() = tr(hintHi, hintEn)
}

data class Taste(
    val bass: Float = 0f,
    val warmth: Float = 0f,
    val vocal: Float = 0f,
    val sparkle: Float = 0f
)

/** One tuning's own settings. [base] is only used by MINE: the tuning it was grown from, if any. */
data class Tune(
    val strength: Float = 1f,
    val taste: Taste = Taste(),
    val eq: List<Float> = List(10) { 0f },
    val base: Style? = null
)

/** Everything the two renderers (system effect and in-app chain) need to make the sound. */
class RenderSpec(
    val gains: FloatArray,
    val preampDb: Float,
    val busMode: Boolean,
    val balance: Float,
    val active: Boolean,
    /** 0 is off; above that, how far the 3D stage opens. */
    val space: Float = 0f,
    val phoneSpace: Boolean = false
) {
    fun gainAt(f: Double): Double = Curve.interp(Curve.GRID, gains, f)
}

object Curve {

    const val BANDS = 64
    val EQ_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    /** Upper edges of 64 log-spaced bands; the last one reaches past 20 kHz. */
    val EDGES = FloatArray(BANDS) { i ->
        if (i == BANDS - 1) 24000f else (20.0 * 1000.0.pow((i + 1.0) / BANDS)).toFloat()
    }
    val GRID = FloatArray(BANDS) { i -> (20.0 * 1000.0.pow((i + 0.5) / BANDS)).toFloat() }

    private val F = floatArrayOf(
        20f, 32f, 50f, 80f, 125f, 200f, 315f, 500f, 1000f, 2000f,
        3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )

    // Punch below 130 Hz, a clear singer instead of a hollow middle, and air above 8 kHz; the
    // 5-7 kHz zone where "s" sounds bite is left almost alone.
    private val FUN_EW300 = floatArrayOf(
        6f, 7f, 7.5f, 6.5f, 4.5f, 2f, 0f, -0.5f, 0f, 0.5f,
        -0.5f, -0.5f, 0f, 1f, 2.5f, 4f, 4f, 3.5f, 3f
    )
    private val WARM_EW300 = floatArrayOf(
        3f, 4.5f, 5.5f, 6f, 6f, 4.8f, 3f, 1.2f, 0f, -1f,
        -3f, -3.5f, -3.2f, -2f, -2f, -1.5f, -2f, -2.5f, -3f
    )
    // Two published EW300 DSP measurements against the AutoEq in-ear target. Treble is drawn as a
    // smooth rise because measurements up there differ too much from ear to ear to copy closely.
    private val CLEAN_EW300 = floatArrayOf(
        -1f, -1f, -1f, -1.2f, -1.8f, -1.6f, -0.8f, 0f, 0f, -0.8f,
        -0.3f, 0.4f, 1.1f, 1.7f, 2f, 2f, 1.3f, 0.6f, 0f
    )
    private val FUN_OTHER = floatArrayOf(
        5f, 6f, 6.5f, 5.5f, 3.5f, 1.2f, -0.5f, -0.8f, 0f, 0.5f,
        0.3f, 0f, 0f, 0.8f, 2f, 3.5f, 3.5f, 3f, 2.5f
    )
    private val WARM_OTHER = floatArrayOf(
        3f, 4f, 4.8f, 5.2f, 5f, 4f, 2.5f, 1f, 0f, -0.8f,
        -2f, -2.5f, -2.5f, -2.2f, -2f, -1.5f, -1.5f, -2f, -2.5f
    )
    private val CLEAN_OTHER = floatArrayOf(
        0f, 0f, 0f, -0.3f, -0.9f, -1.4f, -1.2f, -0.5f, 0f, 0.4f,
        0.5f, 0.4f, 0.3f, 0.4f, 0.8f, 1.2f, 1.2f, 1f, 0.5f
    )
    // Oppo buds already lift the bass, so they get a smaller push there.
    private val FUN_ENCO = floatArrayOf(
        4.5f, 5f, 4.5f, 3f, 1f, -0.5f, -1f, -0.6f, 0f, 0.8f,
        0.6f, 0.3f, 0.3f, 0.8f, 1.8f, 3f, 3.5f, 3f, 2.5f
    )

    private fun table(gear: Gear, style: Style?): FloatArray? = when (style) {
        Style.MINE, null -> null
        Style.FUN -> when (gear) {
            Gear.EW300 -> FUN_EW300
            Gear.ENCO -> FUN_ENCO
            Gear.OTHER -> FUN_OTHER
        }
        Style.WARM -> if (gear == Gear.EW300) WARM_EW300 else WARM_OTHER
        Style.CLEAN -> if (gear == Gear.EW300) CLEAN_EW300 else CLEAN_OTHER
    }

    /** Smooth interpolation on a log-frequency axis that never swings past its own points. */
    fun interp(xs: FloatArray, ys: FloatArray, f: Double): Double {
        if (f <= xs[0]) return ys[0].toDouble()
        val last = xs.size - 1
        if (f >= xs[last]) return ys[last].toDouble()
        var i = 0
        while (f > xs[i + 1]) i++
        fun gap(k: Int) = ln(xs[k + 1].toDouble() / xs[k])
        fun rise(k: Int) = (ys[k + 1] - ys[k]) / gap(k)
        fun slope(k: Int): Double {
            if (k == 0 || k == last) return 0.0
            val a = rise(k - 1)
            val b = rise(k)
            return if (a * b <= 0) 0.0 else 2 * a * b / (a + b)
        }
        val w = gap(i)
        val t = ln(f / xs[i]) / w
        val u = 1 - t
        return ys[i] * u * u * (1 + 2 * t) + ys[i + 1] * t * t * (3 - 2 * t) +
            w * t * u * (u * slope(i) - t * slope(i + 1))
    }

    private fun bell(f: Double, centre: Double, octaves: Double): Double {
        val d = log2(f / centre) / octaves
        return exp(-0.5 * d * d)
    }

    /**
     * @param volume media volume from 0 to 1, used only when [loudness] is on: quiet listening
     * hides bass (and a little treble), so a matching amount is added back.
     */
    fun build(gear: Gear, style: Style, tune: Tune, loudness: Boolean, volume: Float): FloatArray {
        val base = table(gear, if (style == Style.MINE) tune.base else style)
        val taste = tune.taste
        val eq = tune.eq.toFloatArray()
        val quiet = if (loudness) ((0.8f - volume) / 0.8f).coerceIn(0f, 1f) else 0f
        return FloatArray(BANDS) { i ->
            val f = GRID[i].toDouble()
            var g = if (base == null) 0.0 else interp(F, base, f) * tune.strength
            g += taste.bass / (1 + (f / 105).pow(2.4))
            g += taste.warmth * bell(f, 190.0, 0.75)
            g += taste.vocal * bell(f, 2100.0, 0.8)
            g += taste.sparkle / (1 + (6800 / f).pow(3.0))
            g += interp(EQ_FREQS, eq, f)
            g += quiet * (4.5 / (1 + (f / 95).pow(1.8)) + 1.5 / (1 + (8000 / f).pow(3.0)))
            g.coerceIn(-15.0, 15.0).toFloat()
        }
    }

    fun peak(gains: FloatArray): Float = max(0f, gains.max())

    /** Roughly how much louder music gets with this curve, weighted by a typical music spectrum. */
    fun loudnessDb(gains: FloatArray): Float {
        var num = 0.0
        var den = 0.0
        for (i in gains.indices) {
            val f = GRID[i].toDouble()
            val low = (f / 60).pow(2.0)
            var w = low / (1 + low) / (1 + f / 1500)
            if (f > 1500) w *= 2.0
            num += w * 10.0.pow(gains[i] / 10.0)
            den += w
        }
        return (10 * log10(num / den)).toFloat()
    }

    /**
     * How far to turn down before boosting. Turning down by the whole peak is safest but makes a
     * tuned song sound limp, so this aims near the untuned loudness and leaves the short leftover
     * peaks to the limiter.
     */
    fun preampDb(gains: FloatArray, louder: Boolean): Float {
        val peak = peak(gains)
        val loud = loudnessDb(gains)
        return -(loud + (peak - loud) * (if (louder) 0.1f else 0.4f)).coerceIn(0f, peak)
    }

    fun isFlat(gains: FloatArray) = gains.all { abs(it) < 0.05f }
}
