package com.sumitbagvar.purebit.engine

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Virtualizer
import android.util.Log
import com.sumitbagvar.purebit.dsp.Curve
import com.sumitbagvar.purebit.dsp.DspChain
import com.sumitbagvar.purebit.dsp.RenderSpec

/** One Android DynamicsProcessing effect on one audio session (0 is the whole phone). */
class SystemEffect private constructor(val session: Int, private val fx: DynamicsProcessing) {

    private var last: RenderSpec? = null
    private var enabled = false

    fun apply(spec: RenderSpec, allow: Boolean): Boolean = try {
        val want = allow && spec.active
        if (want && spec !== last) {
            write(spec)
            last = spec
        }
        if (want != enabled) {
            fx.enabled = want
            enabled = want
        }
        widen(want && spec.phoneSpace)
        !want || (fx.hasControl() && fx.enabled)
    } catch (e: RuntimeException) {
        Log.w(TAG, "session $session: ${e.message}")
        false
    }

    private fun write(spec: RenderSpec) {
        val old = last
        val gainsChanged = old == null || !old.gains.contentEquals(spec.gains)
        val left = if (spec.balance > 0) 20f * kotlin.math.log10(1f - spec.balance.coerceAtMost(0.99f)) else 0f
        val right = if (spec.balance < 0) 20f * kotlin.math.log10(1f + spec.balance.coerceAtLeast(-0.99f)) else 0f
        // Going quieter first keeps a big curve change from bursting out for a moment.
        val quieterFirst = old == null || spec.preampDb < old.preampDb
        fun gain() {
            fx.setInputGainbyChannel(0, spec.preampDb + left)
            if (CHANNELS > 1) fx.setInputGainbyChannel(1, spec.preampDb + right)
        }
        if (quieterFirst) gain()
        if (gainsChanged) fx.setPreEqAllChannelsTo(eq(spec))
        if (old == null || old.busMode != spec.busMode) fx.setMbcAllChannelsTo(levelling(spec.busMode))
        if (!quieterFirst) gain()
    }

    private var wide: Virtualizer? = null

    /** The phone maker's own 3D effect, the only kind Android lets one app put on another. */
    private fun widen(on: Boolean) {
        if (!on) {
            wide?.let { v -> runCatching { v.release() } }
            wide = null
        } else if (wide == null) wide = try {
            Virtualizer(1000, session).apply {
                forceVirtualizationMode(Virtualizer.VIRTUALIZATION_MODE_BINAURAL)
                if (strengthSupported) setStrength(700)
                enabled = true
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "3d on $session: ${e.message}")
            null
        }
    }

    fun release() {
        widen(false)
        runCatching { fx.enabled = false }
        runCatching { fx.release() }
    }

    companion object {
        private const val TAG = "PureBit"
        private const val CHANNELS = 2

        val phoneHas3d by lazy {
            runCatching {
                AudioEffect.queryEffects().any { it.type == AudioEffect.EFFECT_TYPE_VIRTUALIZER }
            }.getOrDefault(false)
        }
        private val SPLITS = floatArrayOf(160f, 900f, 5000f, 24000f)

        fun attach(session: Int, spec: RenderSpec): SystemEffect? = try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS,
                true, Curve.BANDS, true, SPLITS.size, false, 0, true
            )
                .setPreferredFrameDuration(40f)
                .setPreEqAllChannelsTo(eq(spec))
                .setMbcAllChannelsTo(levelling(spec.busMode))
                .setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 80f, 20f, -0.5f, 0f))
                .setInputGainAllChannelsTo(spec.preampDb)
                .build()
            SystemEffect(session, DynamicsProcessing(1000, session, config))
        } catch (e: RuntimeException) {
            Log.w(TAG, "attach $session failed: ${e.message}")
            null
        }

        private fun eq(spec: RenderSpec) = DynamicsProcessing.Eq(true, true, Curve.BANDS).apply {
            for (i in 0 until Curve.BANDS) {
                setBand(i, DynamicsProcessing.EqBand(true, Curve.EDGES[i], spec.gains[i]))
            }
        }

        private fun levelling(on: Boolean) = DynamicsProcessing.Mbc(true, true, SPLITS.size).apply {
            for (i in SPLITS.indices) {
                setBand(
                    i, DynamicsProcessing.MbcBand(
                        true, SPLITS[i], 30f, 450f,
                        if (on) DspChain.LEVEL_RATIO.toFloat() else 1f,
                        if (on) DspChain.LEVEL_THRESHOLD.toFloat() - 6f else 0f,
                        6f, -120f, 1f, 0f,
                        if (on) DspChain.LEVEL_MAKEUP.toFloat() else 0f
                    )
                )
            }
        }
    }
}
