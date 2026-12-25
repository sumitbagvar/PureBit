package com.sumitbagvar.purebit.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D listening for ordinary stereo songs. Each moment is split, per frequency, into what sits in
 * the middle (usually the singer), what is placed to a side, and the ambience around them. Those
 * parts are then heard from the front, the front corners and around the listener, using ear
 * responses measured on a real person inside a small modelled room. Finally the tone and loudness
 * are matched back to the song, so only the space changes. Below about 110 Hz nothing is touched.
 */
class Spatial(sampleRate: Int, bank: FloatArray) {

    private val scale = if (sampleRate <= 50000) 1 else if (sampleRate <= 100000) 2 else 4
    private val size = 4096 * scale
    private val window = 2048 * scale
    private val hop = 512 * scale
    private val bins = size / 2 + 1
    private val fft = Fft(size)

    private val shape = DoubleArray(window) { sin(PI * (it + 0.5) / window).pow(2) / (window / hop / 2.0) }
    private val low = DoubleArray(bins) { 1 / (1 + (it * sampleRate.toDouble() / size / 110).pow(4)) }
    private val from = IntArray(bins)
    private val to = IntArray(bins)

    /** source -> ear (near, far) -> impulse response at this sample rate */
    private val direct: Array<Array<DoubleArray>>
    private val room: Array<Array<DoubleArray>>

    private val hRe = Array(6) { DoubleArray(bins) }
    private val hIm = Array(6) { DoubleArray(bins) }
    private var amount = -1f

    private val history = DoubleArray(window * 2)
    private val tail = DoubleArray((size + hop) * 2)
    private val ready = DoubleArray(hop * 2)
    private var filled = 0
    private var fed = 0L

    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private val pl = DoubleArray(bins)
    private val pr = DoubleArray(bins)
    private val cRe = DoubleArray(bins)
    private val cIm = DoubleArray(bins)
    private val before = DoubleArray(bins)
    private val after = DoubleArray(bins)
    private val sumBefore = DoubleArray(bins + 1)
    private val sumAfter = DoubleArray(bins + 1)
    private val yRe = Array(2) { DoubleArray(bins) }
    private val yIm = Array(2) { DoubleArray(bins) }
    private val follow = 1 - exp(-hop / (0.05 * sampleRate))
    private val match = 1 - exp(-hop / (0.25 * sampleRate))

    private var wet = 0.0
    private val fade = 1 / (0.06 * sampleRate)

    init {
        val hz = sampleRate.toDouble() / size
        for (k in 0 until bins) {
            from[k] = min(bins - 1, Math.ceil(k / 1.15).toInt())
            to[k] = min(bins, max(from[k] + 1, Math.ceil(k * 1.15 + 12 / hz).toInt()))
        }
        val each = (DIRECT + ROOM) * 2
        direct = Array(SOURCES) { s -> Array(2) { e -> resample(bank, s * each + e * DIRECT, DIRECT, sampleRate) } }
        room = Array(SOURCES) { s -> Array(2) { e -> resample(bank, s * each + DIRECT * 2 + e * ROOM, ROOM, sampleRate) } }
        reset()
    }

    private fun resample(src: FloatArray, at: Int, length: Int, rate: Int): DoubleArray {
        val ratio = 48000.0 / rate
        if (rate == 48000) return DoubleArray(length) { src[at + it].toDouble() }
        val cut = min(1.0, 1 / ratio)
        val n = min((length / ratio).toInt(), size - window)
        return DoubleArray(n) { i ->
            val x = i * ratio
            val c = x.toInt()
            var s = 0.0
            for (j in c - 15..c + 16) {
                if (j < 0 || j >= length) continue
                val d = (x - j)
                val t = PI * d * cut
                val sinc = if (d == 0.0) 1.0 else sin(t) / t
                s += src[at + j] * sinc * cut * (0.5 + 0.5 * cos(PI * d / 17))
            }
            s * ratio
        }
    }

    private fun prepare(next: Float) {
        amount = next
        val front = if (next < 0.34f) 1 else if (next < 0.67f) 2 else 3
        val roomGain = 0.45 + 0.75 * next
        for ((slot, source) in intArrayOf(0, front, 4).withIndex()) {
            val g = when (slot) {
                0 -> roomGain * 0.8
                1 -> roomGain
                else -> 1.0
            }
            re.fill(0.0)
            im.fill(0.0)
            for (e in 0..1) {
                val out = if (e == 0) re else im
                direct[source][e].forEachIndexed { i, v -> out[i] += v }
                room[source][e].forEachIndexed { i, v -> out[i] += v * g }
            }
            fft.run(re, im)
            for (k in 0 until bins) {
                val m = (size - k) and (size - 1)
                hRe[slot * 2][k] = (re[k] + re[m]) / 2
                hIm[slot * 2][k] = (im[k] - im[m]) / 2
                hRe[slot * 2 + 1][k] = (im[k] + im[m]) / 2
                hIm[slot * 2 + 1][k] = (re[m] - re[k]) / 2
            }
        }
    }

    fun reset() {
        history.fill(0.0)
        tail.fill(0.0)
        ready.fill(0.0)
        pl.fill(1e-12)
        pr.fill(1e-12)
        cRe.fill(0.0)
        cIm.fill(0.0)
        before.fill(1e-9)
        after.fill(1e-9)
        filled = 0
        fed = 0
        wet = 0.0
    }

    /** Stereo only, in place. [target] of 0 fades out and then costs nothing. */
    fun process(x: DoubleArray, frames: Int, target: Float) {
        if (target <= 0f && wet == 0.0) {
            if (fed != 0L) reset()
            return
        }
        if (target > 0f && target != amount) prepare(target)
        for (f in 0 until frames) {
            val i = f * 2
            val h = (window - hop + filled) * 2
            history[h] = x[i]
            history[h + 1] = x[i + 1]
            val a = ready[filled * 2]
            val b = ready[filled * 2 + 1]
            if (target <= 0f) wet = max(0.0, wet - fade)
            else if (fed > window + hop) wet = min(1.0, wet + fade)
            x[i] += (a - x[i]) * wet
            x[i + 1] += (b - x[i + 1]) * wet
            fed++
            if (++filled == hop) {
                filled = 0
                frame()
            }
        }
    }

    private fun frame() {
        re.fill(0.0)
        im.fill(0.0)
        for (i in 0 until window) {
            re[i] = history[i * 2] * shape[i]
            im[i] = history[i * 2 + 1] * shape[i]
        }
        System.arraycopy(history, hop * 2, history, 0, (window - hop) * 2)
        fft.run(re, im)

        val a = amount.toDouble()
        val around = 0.75 + 0.6 * a
        // Left and right travel through one transform as its real and imaginary halves.
        for (k in 0 until bins) {
            val m = (size - k) and (size - 1)
            val lr = (re[k] + re[m]) / 2
            val li = (im[k] - im[m]) / 2
            val rr = (im[k] + im[m]) / 2
            val ri = (re[m] - re[k]) / 2
            yRe[0][k] = lr
            yIm[0][k] = li
            yRe[1][k] = rr
            yIm[1][k] = ri
            pl[k] += follow * (lr * lr + li * li - pl[k])
            pr[k] += follow * (rr * rr + ri * ri - pr[k])
            cRe[k] += follow * (lr * rr + li * ri - cRe[k])
            cIm[k] += follow * (li * rr - lr * ri - cIm[k])
        }
        for (k in 0 until bins) {
            var p = 0.0
            var q = 0.0
            var cr = 0.0
            var ci = 0.0
            for (j in max(0, k - 2)..min(bins - 1, k + 2)) {
                p += pl[j]
                q += pr[j]
                cr += cRe[j]
                ci += cIm[j]
            }
            val alike = min(1.0, (cr * cr + ci * ci) / (p * q + 1e-30))
            val same = (2 * cr / (p + q + 1e-20)).coerceIn(0.0, 1.0)
            val middle = same * same
            val loose = sqrt(1 - alike)
            val lr = yRe[0][k]
            val li = yIm[0][k]
            val rr = yRe[1][k]
            val ri = yIm[1][k]
            val mr = (lr + rr) / 2 * middle
            val mi = (li + ri) / 2 * middle
            val firm = 1 - loose
            val soft = loose * around
            val flr = (lr - mr) * firm
            val fli = (li - mi) * firm
            val frr = (rr - mr) * firm
            val fri = (ri - mi) * firm
            val slr = (lr - mr) * soft
            val sli = (li - mi) * soft
            val srr = (rr - mr) * soft
            val sri = (ri - mi) * soft
            var olr = 0.0
            var oli = 0.0
            var orr = 0.0
            var ori = 0.0
            fun near(h: Int, xr: Double, xi: Double, zr: Double, zi: Double) {
                val nr = hRe[h][k]
                val ni = hIm[h][k]
                val fr = hRe[h + 1][k]
                val fi = hIm[h + 1][k]
                olr += xr * nr - xi * ni + zr * fr - zi * fi
                oli += xr * ni + xi * nr + zr * fi + zi * fr
                orr += zr * nr - zi * ni + xr * fr - xi * fi
                ori += zr * ni + zi * nr + xr * fi + xi * fr
            }
            // The middle keeps true left/right reflections, which is why it is not mirrored.
            olr += mr * hRe[0][k] - mi * hIm[0][k]
            oli += mr * hIm[0][k] + mi * hRe[0][k]
            orr += mr * hRe[1][k] - mi * hIm[1][k]
            ori += mr * hIm[1][k] + mi * hRe[1][k]
            near(2, flr, fli, frr, fri)
            near(4, slr, sli, srr, sri)
            val keep = low[k]
            val rest = 1 - keep
            yRe[0][k] = olr * rest + lr * keep
            yIm[0][k] = oli * rest + li * keep
            yRe[1][k] = orr * rest + rr * keep
            yIm[1][k] = ori * rest + ri * keep
            before[k] += match * (lr * lr + li * li + rr * rr + ri * ri - before[k])
            after[k] += match * (yRe[0][k].pow(2) + yIm[0][k].pow(2) + yRe[1][k].pow(2) + yIm[1][k].pow(2) - after[k])
        }
        for (k in 0 until bins) {
            sumBefore[k + 1] = sumBefore[k] + before[k]
            sumAfter[k + 1] = sumAfter[k] + after[k]
        }
        for (k in 0 until bins) {
            val n = to[k] - from[k]
            val g = sqrt(((sumBefore[to[k]] - sumBefore[from[k]]) / n + 1e-9) / ((sumAfter[to[k]] - sumAfter[from[k]]) / n + 1e-9)).coerceIn(0.4, 2.5)
            for (e in 0..1) {
                yRe[e][k] *= g
                yIm[e][k] *= g
            }
        }
        // Inverse transform by swapping the halves going in and coming out.
        for (k in 0 until bins) {
            val lr = yRe[0][k]
            val li = yIm[0][k]
            val rr = yRe[1][k]
            val ri = yIm[1][k]
            im[k] = lr - ri
            re[k] = li + rr
            if (k in 1 until size / 2) {
                im[size - k] = lr + ri
                re[size - k] = rr - li
            }
        }
        fft.run(re, im)
        for (i in 0 until size) {
            tail[i * 2] += im[i] / size
            tail[i * 2 + 1] += re[i] / size
        }
        System.arraycopy(tail, 0, ready, 0, hop * 2)
        System.arraycopy(tail, hop * 2, tail, 0, size * 2)
        java.util.Arrays.fill(tail, size * 2, tail.size, 0.0)
    }

    companion object {
        private const val SOURCES = 5
        private const val DIRECT = 256
        private const val ROOM = 2048

        /** Ear and room responses, loaded once when the app starts. */
        @Volatile
        var bank: FloatArray? = null

        fun read(bytes: ByteArray): FloatArray {
            val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            return FloatArray(b.remaining()).also { b.get(it) }
        }
    }
}

/** In-place radix-2 complex transform. */
class Fft(private val n: Int) {
    private val wr = DoubleArray(n / 2) { cos(2 * PI * it / n) }
    private val wi = DoubleArray(n / 2) { -sin(2 * PI * it / n) }
    private val swap = IntArray(n).also {
        val bits = Integer.numberOfTrailingZeros(n)
        for (i in 0 until n) it[i] = Integer.reverse(i) ushr (32 - bits)
    }

    fun run(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until n) {
            val j = swap[i]
            if (j > i) {
                val a = re[i]; re[i] = re[j]; re[j] = a
                val b = im[i]; im[i] = im[j]; im[j] = b
            }
        }
        var half = 1
        while (half < n) {
            val step = n / (half * 2)
            var s = 0
            while (s < n) {
                var t = 0
                for (i in s until s + half) {
                    val j = i + half
                    val xr = re[j] * wr[t] - im[j] * wi[t]
                    val xi = re[j] * wi[t] + im[j] * wr[t]
                    re[j] = re[i] - xr
                    im[j] = im[i] - xi
                    re[i] += xr
                    im[i] += xi
                    t += step
                }
                s += half * 2
            }
            half *= 2
        }
    }
}
