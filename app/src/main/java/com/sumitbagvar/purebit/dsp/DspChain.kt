package com.sumitbagvar.purebit.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * In-app sound chain, all in 64-bit: preamp, filter bank, optional bus-mode levelling, balance,
 * safety limiter. Settings glide to their new values so moving a slider does not click.
 */
class DspChain(private val sampleRate: Int, private val channels: Int) {

    private val designer = EqDesigner(sampleRate)
    private val n = designer.centres.size
    private val now = DoubleArray(n)
    private var goal = DoubleArray(n)
    private val b0 = DoubleArray(n)
    private val b1 = DoubleArray(n)
    private val b2 = DoubleArray(n)
    private val a1 = DoubleArray(n)
    private val a2 = DoubleArray(n)
    private val on = BooleanArray(n)
    private val z1 = Array(channels) { DoubleArray(n) }
    private val z2 = Array(channels) { DoubleArray(n) }
    private var gliding = false

    private var preNow = 1.0
    private var preGoal = 1.0
    private val balNow = DoubleArray(channels) { 1.0 }
    private val balGoal = DoubleArray(channels) { 1.0 }
    private var mixNow = 0.0
    private var mixGoal = 0.0

    private var env = 0.0
    private var hp = 0.0
    private var levelGain = 1.0

    // The limiter looks a few milliseconds ahead, so it eases down before a peak instead of
    // slicing it, and the punch of a drum survives.
    private val ahead = max(8, sampleRate / 250)
    private val line = DoubleArray(ahead * channels)
    private val need = DoubleArray(ahead + 1) { 1.0 }
    private var needAt = 0
    private val eased = DoubleArray(ahead) { 1.0 }
    private var easedSum = ahead.toDouble()
    private var limit = 1.0
    private var at = 0
    private var calm = ahead * 200

    private val space = if (channels == 2) Spatial.bank?.let { Spatial(sampleRate, it) } else null

    private val glide = 1 - exp(-BLOCK / (0.03 * sampleRate))
    private val envUp = 1 - exp(-1 / (0.03 * sampleRate))
    private val envDown = 1 - exp(-1 / (0.45 * sampleRate))
    private val hpK = 1 - exp(-2 * Math.PI * 120 / sampleRate)
    private val limitBack = 1 - exp(-1 / (0.08 * sampleRate))

    private var spec: RenderSpec? = null

    fun update(next: RenderSpec) {
        if (next === spec) return
        val first = spec == null
        spec = next
        goal = if (next.active) designer.design(next) else DoubleArray(n)
        preGoal = if (next.active) 10.0.pow(next.preampDb / 20.0) else 1.0
        mixGoal = if (next.active && next.busMode) 1.0 else 0.0
        if (channels == 2) {
            val b = if (next.active) next.balance.toDouble() else 0.0
            balGoal[0] = if (b > 0) 1 - b else 1.0
            balGoal[1] = if (b < 0) 1 + b else 1.0
        }
        if (first) {
            goal.copyInto(now)
            preNow = preGoal
            mixNow = mixGoal
            balGoal.copyInto(balNow)
            for (k in 0 until n) coefficients(k)
        } else {
            gliding = true
        }
    }

    fun reset() {
        for (c in 0 until channels) {
            z1[c].fill(0.0)
            z2[c].fill(0.0)
        }
        env = 0.0
        hp = 0.0
        levelGain = 1.0
        limit = 1.0
        line.fill(0.0)
        need.fill(1.0)
        eased.fill(1.0)
        easedSum = ahead.toDouble()
        calm = ahead * 200
        space?.reset()
    }

    private fun coefficients(k: Int) {
        val g = now[k]
        on[k] = abs(g) > 0.005
        if (!on[k]) {
            for (c in 0 until channels) {
                z1[c][k] = 0.0
                z2[c][k] = 0.0
            }
            return
        }
        val a = 10.0.pow(g / 40)
        val al = designer.alpha[k]
        val a0 = 1 + al / a
        b0[k] = (1 + al * a) / a0
        b1[k] = -2 * designer.cosW[k] / a0
        b2[k] = (1 - al * a) / a0
        a1[k] = b1[k]
        a2[k] = (1 - al / a) / a0
    }

    private fun step() {
        var moving = false
        for (k in 0 until n) {
            val d = goal[k] - now[k]
            if (d == 0.0) continue
            if (abs(d) < 0.01) now[k] = goal[k] else {
                now[k] += d * glide
                moving = true
            }
            coefficients(k)
        }
        preNow += (preGoal - preNow) * glide
        mixNow += (mixGoal - mixNow) * glide
        for (c in 0 until channels) balNow[c] += (balGoal[c] - balNow[c]) * glide
        if (!moving && abs(preGoal - preNow) < 1e-4 && abs(mixGoal - mixNow) < 1e-3) {
            preNow = preGoal
            mixNow = mixGoal
            balGoal.copyInto(balNow)
            gliding = false
        }
    }

    /** Processes interleaved samples in place. */
    fun process(x: DoubleArray, frames: Int) {
        space?.process(x, frames, spec?.takeIf { it.active }?.space ?: 0f)
        var start = 0
        while (start < frames) {
            if (gliding) step()
            val end = min(frames, start + BLOCK)
            block(x, start, end)
            start = end
        }
    }

    private fun block(x: DoubleArray, start: Int, end: Int) {
        for (c in 0 until channels) {
            val s1 = z1[c]
            val s2 = z2[c]
            val gain = preNow * balNow[c]
            var i = start * channels + c
            val stop = end * channels
            while (i < stop) {
                x[i] *= gain
                i += channels
            }
            for (k in 0 until n) {
                if (!on[k]) continue
                var p = s1[k]
                var q = s2[k]
                val c0 = b0[k]
                val c1 = b1[k]
                val c2 = b2[k]
                val d1 = a1[k]
                val d2 = a2[k]
                i = start * channels + c
                while (i < stop) {
                    val v = x[i]
                    val y = c0 * v + p
                    p = c1 * v - d1 * y + q
                    q = c2 * v - d2 * y
                    x[i] = y
                    i += channels
                }
                s1[k] = if (abs(p) < 1e-25) 0.0 else p
                s2[k] = if (abs(q) < 1e-25) 0.0 else q
            }
        }
        val level = mixNow > 0.001
        for (f in start until end) {
            val o = f * channels
            var g = 1.0
            if (level) {
                var mono = 0.0
                for (c in 0 until channels) mono += x[o + c]
                mono /= channels
                hp += (mono - hp) * hpK
                val side = mono - hp
                val p = side * side
                env += (p - env) * (if (p > env) envUp else envDown)
                if (f and 15 == 0) {
                    val db = 10 * log10(max(env, 1e-9))
                    val cut = max(0.0, db - LEVEL_THRESHOLD) * (1 - 1 / LEVEL_RATIO)
                    levelGain = exp(ln(10.0) / 20 * mixNow * (LEVEL_MAKEUP - cut))
                }
                g = levelGain
            }
            var top = 0.0
            for (c in 0 until channels) {
                x[o + c] *= g
                top = max(top, abs(x[o + c]))
            }
            // Switched off means untouched: not even the limiter may alter a sample.
            val hold = if (gliding || spec?.active == true) if (top > CEILING) CEILING / top else 1.0 else 1.0
            need[needAt] = hold
            if (++needAt > ahead) needAt = 0
            if (hold < 1.0) calm = 0
            if (calm < ahead * 200) {
                var lowest = 1.0
                for (v in need) if (v < lowest) lowest = v
                limit = min(lowest, limit + (1 - limit) * limitBack)
                if (limit > 0.99999) limit = 1.0
                easedSum += limit - eased[at]
                eased[at] = limit
                calm++
                if (calm == ahead * 200) {
                    limit = 1.0
                    eased.fill(1.0)
                    easedSum = ahead.toDouble()
                }
            }
            val turn = if (calm >= ahead * 200) 1.0 else min(1.0, easedSum / ahead)
            for (c in 0 until channels) {
                val p = at * channels + c
                val late = line[p]
                line[p] = x[o + c]
                x[o + c] = late * turn
            }
            if (++at == ahead) at = 0
        }
    }

    companion object {
        private const val BLOCK = 64
        private const val CEILING = 0.985
        const val LEVEL_THRESHOLD = -36.0
        const val LEVEL_RATIO = 1.7
        const val LEVEL_MAKEUP = 6.0
    }
}
