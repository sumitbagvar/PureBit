package com.sumitbagvar.purebit.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.ln

/**
 * Turns a target curve into a bank of peaking filters. Neighbouring filters overlap, so the
 * gains are solved together rather than copied from the curve.
 */
class EqDesigner(val sampleRate: Int) {

    val centres: DoubleArray
    val cosW: DoubleArray
    val alpha: DoubleArray
    private val inverse: Array<DoubleArray>

    init {
        val list = ArrayList<Double>()
        var f = 25.0
        while (f <= 19000 && f < sampleRate * 0.42) {
            list.add(f)
            f *= 2.0.pow(SPACING)
        }
        centres = list.toDoubleArray()
        cosW = DoubleArray(centres.size) { cos(2 * PI * centres[it] / sampleRate) }
        alpha = DoubleArray(centres.size) {
            // Bandwidth form: keeps treble filters as wide as asked even close to half the sample rate.
            val w = 2 * PI * centres[it] / sampleRate
            sin(w) * sinh(ln(2.0) / 2 * SPACING * 1.9 * w / sin(w))
        }
        val n = centres.size
        val m = Array(n) { i -> DoubleArray(n) { k -> responseDb(k, 6.0, centres[i]) / 6.0 } }
        inverse = invert(m)
    }

    fun design(spec: RenderSpec): DoubleArray {
        val n = centres.size
        val target = DoubleArray(n) { spec.gainAt(centres[it]) }
        val g = DoubleArray(n)
        repeat(4) {
            val err = DoubleArray(n) { i -> target[i] - totalDb(g, centres[i]) }
            for (i in 0 until n) {
                var s = 0.0
                for (k in 0 until n) s += inverse[i][k] * err[k]
                g[i] = (g[i] + s).coerceIn(-20.0, 20.0)
            }
        }
        for (i in 0 until n) if (abs(g[i]) < 1e-4) g[i] = 0.0
        return g
    }

    fun totalDb(g: DoubleArray, f: Double): Double {
        var s = 0.0
        for (k in g.indices) if (g[k] != 0.0) s += responseDb(k, g[k], f)
        return s
    }

    private fun responseDb(k: Int, gainDb: Double, f: Double): Double {
        val a = 10.0.pow(gainDb / 40)
        val w = 2 * PI * f / sampleRate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2 * w)
        val s2 = sin(2 * w)
        val mid = -2 * cosW[k]
        fun mag2(p0: Double, p2: Double): Double {
            val re = p0 + mid * c1 + p2 * c2
            val im = -(mid * s1 + p2 * s2)
            return re * re + im * im
        }
        val num = mag2(1 + alpha[k] * a, 1 - alpha[k] * a)
        val den = mag2(1 + alpha[k] / a, 1 - alpha[k] / a)
        return 10 * log10(num / den)
    }

    private fun invert(src: Array<DoubleArray>): Array<DoubleArray> {
        val n = src.size
        val a = Array(n) { i -> DoubleArray(2 * n) { j -> if (j < n) src[i][j] else if (j - n == i) 1.0 else 0.0 } }
        for (c in 0 until n) {
            var p = c
            for (r in c + 1 until n) if (abs(a[r][c]) > abs(a[p][c])) p = r
            val t = a[c]; a[c] = a[p]; a[p] = t
            val d = a[c][c]
            for (j in 0 until 2 * n) a[c][j] /= d
            for (r in 0 until n) if (r != c) {
                val m = a[r][c]
                if (m != 0.0) for (j in 0 until 2 * n) a[r][j] -= m * a[c][j]
            }
        }
        return Array(n) { i -> a[i].copyOfRange(n, 2 * n) }
    }

    companion object {
        private const val SPACING = 0.45
    }
}
