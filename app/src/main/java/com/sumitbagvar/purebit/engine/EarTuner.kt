package com.sumitbagvar.purebit.engine

import com.sumitbagvar.purebit.dsp.Taste
import java.util.Random

/**
 * Finds a listener's taste from "A or B?" answers. Each of the four qualities is tried with a
 * wide gap first and a narrow one later. Which side is louder in that quality is shuffled, so
 * habitually picking A cannot steer the result.
 */
class EarTuner(start: Taste, private val random: Random = Random()) {

    enum class Pick { A, B, SAME }

    private val x = floatArrayOf(start.bass, start.warmth, start.vocal, start.sparkle)
    private var flipped = false

    var round = 0
        private set
    val done get() = round >= ROUNDS
    val taste get() = Taste(x[0], x[1], x[2], x[3])

    lateinit var a: Taste
        private set
    lateinit var b: Taste
        private set

    init {
        prepare()
    }

    private fun axis() = ORDER[round % 4]
    private fun gap() = if (round < 4) 3f else 1.5f

    private fun shifted(by: Float): Taste {
        val y = x.copyOf()
        y[axis()] = (y[axis()] + by).coerceIn(-LIMIT, LIMIT)
        return Taste(y[0], y[1], y[2], y[3])
    }

    private fun prepare() {
        if (done) return
        flipped = random.nextBoolean()
        val up = shifted(gap())
        val down = shifted(-gap())
        a = if (flipped) down else up
        b = if (flipped) up else down
    }

    fun choose(pick: Pick) {
        if (done) return
        if (pick != Pick.SAME) {
            val up = (pick == Pick.A) != flipped
            val move = if (round < 4) 2f else 1f
            x[axis()] = (x[axis()] + if (up) move else -move).coerceIn(-LIMIT, LIMIT)
        }
        round++
        prepare()
    }

    companion object {
        const val ROUNDS = 8
        const val LIMIT = 6f
        private val ORDER = intArrayOf(0, 3, 2, 1)
    }
}
