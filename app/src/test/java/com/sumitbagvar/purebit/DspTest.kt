package com.sumitbagvar.purebit

import com.sumitbagvar.purebit.data.LyricsStore
import com.sumitbagvar.purebit.dsp.*
import com.sumitbagvar.purebit.engine.EarTuner
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class DspTest {
    private fun spec(
        gear: Gear = Gear.EW300, style: Style = Style.FUN, taste: Taste = Taste(),
        eq: FloatArray = FloatArray(10), bus: Boolean = false, loud: Boolean = false
    ): RenderSpec {
        val g = Curve.build(gear, style, 1f, taste, eq, loud, 0.3f)
        return RenderSpec(g, -Curve.peak(g), bus, 0f, true)
    }

    private fun sine(f: Double, rate: Int, amp: Double, secs: Double) =
        DoubleArray((rate * secs).toInt() * 2) { amp * sin(2 * PI * f * (it / 2) / rate) }

    private fun rms(x: DoubleArray): Double {
        val from = x.size / 2
        var s = 0.0
        for (i in from until x.size) s += x[i] * x[i]
        return sqrt(s / (x.size - from))
    }

    @Test fun filterBankFollowsEveryCurve() {
        for (rate in listOf(44100, 48000, 96000, 192000)) for (gear in Gear.values()) for (style in Style.values()) {
            val s = spec(gear, style, Taste(4f, -3f, 2f, 5f), loud = true)
            val d = EqDesigner(rate)
            val g = d.design(s)
            var f = 25.0
            while (f < 16000) {
                val e = abs(d.totalDb(g, f) - s.gainAt(f))
                assertTrue("$rate $gear $style $f Hz off by $e", e < 0.8)
                f *= 1.07
            }
        }
    }

    @Test fun runningAudioMatchesTheCurve() {
        val s = spec()
        for (f in listOf(40.0, 100.0, 1000.0, 3150.0, 10000.0)) {
            val x = sine(f, 48000, 0.1, 1.0)
            val before = rms(x)
            val c = DspChain(48000, 2)
            c.update(s)
            c.process(x, x.size / 2)
            assertEquals(s.gainAt(f) + s.preampDb, 20 * log10(rms(x) / before), 0.8)
        }
    }

    @Test fun neverClipsOnHarshInput() {
        val s = spec(taste = Taste(6f, 6f, 6f, 6f), eq = FloatArray(10) { 9f }, bus = true)
        val r = java.util.Random(4)
        val x = DoubleArray(96000) { if (r.nextBoolean()) 1.0 else -1.0 }
        val c = DspChain(48000, 2)
        c.update(s)
        c.process(x, x.size / 2)
        assertTrue(x.all { it.isFinite() && abs(it) <= 1.0 })
    }

    @Test fun fullScaleToneStaysUntouchedByTheLimiter() {
        val s = spec()
        val x = sine(50.0, 48000, 0.98, 1.0)
        val before = rms(x)
        val c = DspChain(48000, 2)
        c.update(s)
        c.process(x, x.size / 2)
        assertEquals(s.gainAt(50.0) + s.preampDb, 20 * log10(rms(x) / before), 0.5)
    }

    @Test fun inactiveChainIsBitTransparent() {
        val g = FloatArray(Curve.BANDS)
        val c = DspChain(44100, 2)
        c.update(RenderSpec(g, 0f, false, 0f, false))
        val x = DoubleArray(20000) { ((it * 7919) % 65536 - 32768) / 32768.0 }
        val y = x.copyOf()
        c.process(y, y.size / 2)
        assertArrayEquals(x, y, 0.0)
    }

    @Test fun slidersDoNotClick() {
        val c = DspChain(48000, 2)
        c.update(spec(style = Style.FLAT))
        val x = sine(200.0, 48000, 0.3, 0.6)
        val half = x.size / 4
        val a = x.copyOfRange(0, half * 2)
        val b = x.copyOfRange(half * 2, x.size)
        c.process(a, a.size / 2)
        c.update(spec(taste = Taste(6f, 4f, -4f, 6f)))
        c.process(b, b.size / 2)
        val y = a + b
        var jump = 0.0
        for (i in 2 until y.size) jump = max(jump, abs(y[i] - y[i - 2]))
        assertTrue("jump $jump", jump < 0.3 * 2 * PI * 200 / 48000 * 2.2)
    }

    @Test fun busModeLiftsQuietMoreThanLoud() {
        fun change(amp: Double): Double {
            val x = sine(1000.0, 48000, amp, 3.0)
            val before = rms(x)
            val c = DspChain(48000, 2)
            c.update(RenderSpec(FloatArray(Curve.BANDS), 0f, true, 0f, true))
            c.process(x, x.size / 2)
            return 20 * log10(rms(x) / before)
        }
        assertTrue(change(0.005) > 4)
        assertTrue(change(0.5) < 0)
    }

    @Test fun earTunerFindsWhatTheListenerLikes() {
        val wish = floatArrayOf(4f, 1f, -2f, 3f)
        val t = EarTuner(Taste(), java.util.Random(1))
        var rounds = 0
        while (!t.done) {
            fun miss(x: Taste) = abs(x.bass - wish[0]) + abs(x.warmth - wish[1]) + abs(x.vocal - wish[2]) + abs(x.sparkle - wish[3])
            t.choose(if (miss(t.a) < miss(t.b)) EarTuner.Pick.A else EarTuner.Pick.B)
            rounds++
        }
        assertEquals(EarTuner.ROUNDS, rounds)
        assertEquals(wish[0], t.taste.bass, 1.6f)
        assertEquals(wish[1], t.taste.warmth, 1.6f)
        assertEquals(wish[2], t.taste.vocal, 1.6f)
        assertEquals(wish[3], t.taste.sparkle, 1.6f)
    }
}

class SessionTest {
    @Test fun readsOnlyOtherAppsThatArePlaying() {
        val d = """
          AudioPlaybackConfiguration piid:7 deviceIds:[2] type:android.media.AudioTrack u/pid:10100/900 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MUSIC flags=0x800 tags= bundle=null sessionId:137 mutedState:none  FormatInfo{}
          AudioPlaybackConfiguration piid:8 deviceIds:[2] type:android.media.AudioTrack u/pid:10101/901 state:paused attr:AudioAttributes: usage=USAGE_MEDIA content=X flags=0x0 tags= bundle=null sessionId:145 mutedState:none
          AudioPlaybackConfiguration piid:9 deviceIds:[2] type:android.media.AudioTrack u/pid:10102/902 state:started attr:AudioAttributes: usage=USAGE_NOTIFICATION content=X flags=0x0 tags= bundle=null sessionId:153 mutedState:none
          AudioPlaybackConfiguration piid:10 deviceIds:[2] type:android.media.AudioTrack u/pid:10103/903 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=X flags=0x0 tags= bundle=null sessionId:161 mutedState:none
        """
        assertEquals(setOf(137), com.sumitbagvar.purebit.engine.PlayingSessions.parse(d, 10103))
    }
}

class LyricsTest {
    @Test fun readsSyncedAndPlainWords() {
        val l = LyricsStore.parse("[ar:x]\n[00:12.50]one\n[01:02.345][00:05]two")
        assertTrue(l.synced)
        assertEquals(listOf(5000L, 12500L, 62345L), l.lines.map { it.at })
        assertFalse(LyricsStore.parse("one\ntwo").synced)
    }
}
