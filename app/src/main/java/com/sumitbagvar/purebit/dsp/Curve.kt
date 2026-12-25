package com.sumitbagvar.purebit.dsp

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow

/** Which earphone the curve is meant for. Only the EW300 DSP has published measurements behind it. */
enum class Gear(val label: String) {
    EW300("Simgot EW300 DSP"),
    ENCO("Oppo Enco"),
    OTHER("कोई और")
}

enum class Style(val label: String, val hint: String) {
    FUN("मज़ेदार", "गहरा बेस, खुली चमक"),
    WARM("गर्म", "भरी हुई, नरम आवाज़"),
    CLEAN("साफ़", "हर साज़ बराबर"),
    FLAT("असली", "कोई बदलाव नहीं")
}

data class Taste(
    val bass: Float = 0f,
    val warmth: Float = 0f,
    val vocal: Float = 0f,
    val sparkle: Float = 0f
)

/** Everything the two renderers (system effect and in-app chain) need to make the sound. */
class RenderSpec(
    val gains: FloatArray,
    val preampDb: Float,
    val busMode: Boolean,
    val balance: Float,
    val active: Boolean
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

    private val FUN_EW300 = floatArrayOf(
        3.5f, 4.8f, 5.2f, 4.4f, 2.6f, 0.9f, -0.2f, -0.2f, 0f, -0.8f,
        -1.6f, -1.4f, -0.2f, 1.6f, 2.4f, 3.0f, 2.0f, 1.5f, 1f
    )
    private val WARM_EW300 = floatArrayOf(
        1.5f, 2.8f, 4.0f, 4.6f, 4.0f, 2.8f, 1.6f, 0.4f, 0f, -1.4f,
        -2.6f, -2.8f, -1.6f, 0.4f, 1.2f, 1.5f, 0f, -0.5f, -1f
    )
    // Average of two published EW300 DSP measurements against the AutoEq in-ear target, softened.
    private val CLEAN_EW300 = floatArrayOf(
        -1.4f, -1.9f, -1.7f, -1.3f, -1.8f, -1.7f, -0.9f, 0.1f, 0.2f, -1.1f,
        -0.2f, 0.6f, 1.5f, 2.6f, 1.8f, 2.4f, -0.6f, 0f, 0f
    )
    private val FUN_OTHER = floatArrayOf(
        3.0f, 4.0f, 4.2f, 3.4f, 1.8f, 0.2f, -0.8f, -0.8f, 0f, 0.3f,
        0.3f, 0.3f, 0.3f, 0.6f, 1.6f, 2.4f, 2.2f, 1.8f, 1.5f
    )
    private val WARM_OTHER = floatArrayOf(
        1.5f, 2.4f, 3.0f, 3.4f, 3.0f, 2.0f, 1.0f, 0.2f, 0f, -0.6f,
        -1.2f, -1.4f, -1.2f, -1.0f, -0.6f, 0f, 0f, -0.5f, -1f
    )
    private val CLEAN_OTHER = floatArrayOf(
        0f, 0f, 0f, -0.3f, -0.9f, -1.4f, -1.2f, -0.5f, 0f, 0.5f,
        0.6f, 0.4f, 0f, 0f, 0.6f, 1.2f, 1.2f, 1.0f, 0.5f
    )
    // Oppo buds already lift the bass, so they get a smaller push there.
    private val FUN_ENCO = floatArrayOf(
        2.5f, 2.6f, 2.0f, 1.0f, 0f, -1.0f, -1.2f, -0.6f, 0f, 0.8f,
        0.8f, 0.6f, 0.4f, 0.6f, 1.4f, 2.0f, 2.2f, 2.0f, 1.5f
    )

    private fun table(gear: Gear, style: Style): FloatArray? = when (style) {
        Style.FLAT -> null
        Style.FUN -> when (gear) {
            Gear.EW300 -> FUN_EW300
            Gear.ENCO -> FUN_ENCO
            Gear.OTHER -> FUN_OTHER
        }
        Style.WARM -> if (gear == Gear.EW300) WARM_EW300 else WARM_OTHER
        Style.CLEAN -> if (gear == Gear.EW300) CLEAN_EW300 else CLEAN_OTHER
    }

    /** Smooth (cosine) interpolation on a log-frequency axis. */
    fun interp(xs: FloatArray, ys: FloatArray, f: Double): Double {
        if (f <= xs[0]) return ys[0].toDouble()
        if (f >= xs[xs.size - 1]) return ys[ys.size - 1].toDouble()
        var i = 0
        while (f > xs[i + 1]) i++
        val t = ln(f / xs[i]) / ln((xs[i + 1] / xs[i]).toDouble())
        val s = (1 - cos(t * Math.PI)) / 2
        return ys[i] + (ys[i + 1] - ys[i]) * s
    }

    private fun bell(f: Double, centre: Double, octaves: Double): Double {
        val d = log2(f / centre) / octaves
        return exp(-0.5 * d * d)
    }

    /**
     * @param volume media volume from 0 to 1, used only when [loudness] is on: quiet listening
     * hides bass (and a little treble), so a matching amount is added back.
     */
    fun build(
        gear: Gear,
        style: Style,
        strength: Float,
        taste: Taste,
        eq: FloatArray,
        loudness: Boolean,
        volume: Float
    ): FloatArray {
        val base = table(gear, style)
        val quiet = if (loudness) ((0.8f - volume) / 0.8f).coerceIn(0f, 1f) else 0f
        return FloatArray(BANDS) { i ->
            val f = GRID[i].toDouble()
            var g = if (base == null) 0.0 else interp(F, base, f) * strength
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

    fun isFlat(gains: FloatArray) = gains.all { abs(it) < 0.05f }
}
