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
        val g = Curve.build(gear, style, Tune(taste = taste, eq = eq.toList()), loud, 0.3f)
        return RenderSpec(g, Curve.preampDb(g, false), bus, 0f, true)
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

    @Test fun ordinaryLevelsStayUntouchedByTheLimiter() {
        val s = spec()
        val x = sine(50.0, 48000, 0.5, 1.0)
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
        // Only the limiter's few milliseconds of look-ahead separate them; every sample is identical.
        val late = 44100 / 250 * 2
        assertArrayEquals(x.copyOfRange(0, x.size - late), y.copyOfRange(late, y.size), 0.0)
    }

    @Test fun slidersDoNotClick() {
        val c = DspChain(48000, 2)
        c.update(spec(style = Style.MINE))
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

class CharacterTest {
    private fun at(style: Style, f: Double, gear: Gear = Gear.EW300): Double {
        val g = Curve.build(gear, style, Tune(), false, 1f)
        return Curve.interp(Curve.GRID, g, f)
    }

    @Test fun everyTuningHasItsOwnCharacter() {
        for (gear in Gear.values()) {
            assertTrue(at(Style.FUN, 50.0, gear) - at(Style.FUN, 400.0, gear) > 4)
            assertTrue(at(Style.FUN, 11000.0, gear) > 2.5)
            assertTrue(at(Style.WARM, 160.0, gear) > 4 && at(Style.WARM, 5000.0, gear) < -2)
            for (f in listOf(30.0, 100.0, 400.0, 1000.0, 3000.0, 7000.0, 12000.0)) assertTrue(abs(at(Style.CLEAN, f, gear)) < 2.1)
        }
    }

    @Test fun turningTheEngineOnDoesNotMakeSongsLimp() {
        for (style in Style.values()) {
            val g = Curve.build(Gear.EW300, style, Tune(), false, 1f)
            assertTrue("$style", Curve.loudnessDb(g) + Curve.preampDb(g, false) > -2.6)
        }
    }

    @Test fun oldSharedSlidersBecomeMine() {
        val old = org.json.JSONObject("""{"on":true,"gear":"EW300","gearChosen":true,"style":"CLEAN","strength":1.5,"bass":1,"warmth":3,"vocal":3,"sparkle":-1,"eq":[0,0,0,0,0,0,0,0,0,0],"verified":true}""")
        val p = com.sumitbagvar.purebit.engine.Profile.fromJson(old)
        assertEquals(Tune(), p.tune)
        assertEquals(Taste(1f, 3f, 3f, -1f), p.copy(style = Style.MINE).tune.taste)
        assertEquals(true, p.verified)
        assertEquals(p, com.sumitbagvar.purebit.engine.Profile.fromJson(p.toJson()))
    }
}

class SpatialTest {
    private val bank = Spatial.read(java.io.File("src/main/res/raw/space.bin").readBytes())
    private val r = java.util.Random(3)

    private fun pink(n: Int): DoubleArray {
        val b = DoubleArray(3)
        return DoubleArray(n) {
            val w = r.nextGaussian() * 0.05
            b[0] = 0.99765 * b[0] + w * 0.0990460
            b[1] = 0.96300 * b[1] + w * 0.2965164
            b[2] = 0.57000 * b[2] + w * 1.0526913
            b[0] + b[1] + b[2] + w * 0.1848
        }
    }

    private fun run(rate: Int, left: DoubleArray, right: DoubleArray, stage: Stage): DoubleArray {
        val x = DoubleArray(left.size * 2) { if (it % 2 == 0) left[it / 2] else right[it / 2] }
        val s = Spatial(rate, bank)
        var at = 0
        while (at < left.size) { // uneven pieces, like a real decoder delivers
            val n = min(1000 + at % 777, left.size - at)
            val part = x.copyOfRange(at * 2, (at + n) * 2)
            s.process(part, n, stage)
            part.copyInto(x, at * 2)
            at += n
        }
        return x
    }

    private fun power(x: DoubleArray, side: Int): Double {
        var p = 0.0
        for (i in x.size / 4 until x.size / 2) p += x[i * 2 + side].pow(2)
        return p
    }

    private fun db(a: Double, b: Double) = 10 * log10((a + 1e-12) / (b + 1e-12))

    @Test fun placesSoundsWhereTheyBelong() {
        for (rate in listOf(44100, 48000, 96000)) for (room in Room.values()) for (ear in listOf(0.84f, 1f, 1.16f)) {
            val amount = Stage(room, 0.7f, ear)
            val a = pink(rate * 3)
            val zero = DoubleArray(a.size)
            val middle = run(rate, a, a, amount)
            val dry = DoubleArray(a.size * 2) { a[it / 2] }
            assertEquals("singer centred", 0.0, db(power(middle, 0), power(middle, 1)), 1.0)
            assertEquals("same loudness $room", 0.0, db(power(middle, 0) + power(middle, 1), power(dry, 0) + power(dry, 1)), 1.5)
            val left = run(rate, a, zero, amount)
            val tilt = db(power(left, 0), power(left, 1))
            assertTrue("a left guitar is heard by both ears, left stronger: $tilt", tilt > 3 && tilt < 15)
            assertEquals(0.0, db(power(left, 0) + power(left, 1), power(dry, 0)), 1.5)
        }
    }

    @Test fun offCostsNothingAndSwitchingDoesNotClick() {
        val s = Spatial(48000, bank)
        val x = DoubleArray(96000 * 2) { 0.3 * sin(2 * PI * 300 * (it / 2) / 48000) }
        val y = x.copyOf()
        s.process(y, 1000, null)
        assertArrayEquals(x, y, 0.0)
        var jump = 0.0
        var last = 0.0
        for (b in 0 until 96) {
            val part = x.copyOfRange(b * 2000, (b + 1) * 2000)
            s.process(part, 1000, if (b < 10 || b > 60) null else Stage())
            for (i in 0 until 1000) {
                jump = max(jump, abs(part[i * 2] - last))
                last = part[i * 2]
            }
        }
        assertTrue("jump $jump", jump < 0.05)
    }

    @Test fun runsFarFasterThanRealTime() {
        val a = pink(48000 * 10)
        val t = System.nanoTime()
        run(48000, a, a, Stage())
        val s = (System.nanoTime() - t) / 1e9
        println("3D: 10 s of music in $s s")
        assertTrue(s < 3)
    }

    /** How alike the two ears hear a normal song: 1 is stuck inside the head. */
    @Test fun roomsOpenUpMoreAndMore() {
        val n = 48000 * 4
        val mid = pink(n); val a = pink(n); val b = pink(n); val c = pink(n); val d = pink(n)
        val l = DoubleArray(n) { mid[it] + 0.6 * a[it] + 0.25 * c[it] }
        val r = DoubleArray(n) { mid[it] + 0.6 * b[it] + 0.25 * d[it] }
        fun alike(x: DoubleArray): Double {
            var best = 0.0
            for (lag in -40..40) {
                var p = 0.0; var q = 0.0; var s = 0.0
                for (i in n / 2 until n - 50) {
                    val u = x[i * 2]; val v = x[(i + lag) * 2 + 1]
                    p += u * u; q += v * v; s += u * v
                }
                best = max(best, abs(s) / sqrt(p * q))
            }
            return best
        }
        val flat = alike(DoubleArray(n * 2) { if (it % 2 == 0) l[it / 2] else r[it / 2] })
        val out = Room.values().map { alike(run(48000, l, r, Stage(it, 0.7f))) }
        println("ears alike: stereo $flat, rooms $out")
        assertTrue("$flat $out", out[0] < flat - 0.1 && out[1] < out[0] && out[2] < out[1] + 0.05 && out[1] < 0.5)
    }

    @Test fun theTailDiesAwayAndNeverRuns() {
        val s = Spatial(48000, bank)
        val x = DoubleArray(48000 * 2 * 8)
        for (i in 0 until 48000 * 2 * 2) x[i] = r.nextGaussian() * 0.2
        s.process(x, 48000 * 8, Stage(Room.CONCERT, 1f))
        assertTrue(x.all { it.isFinite() && abs(it) < 4 })
        assertTrue((x.size - 9600 until x.size).all { abs(x[it]) < 1e-3 })
    }
}
