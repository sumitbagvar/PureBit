package com.sumitbagvar.purebit.dsp

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.sumitbagvar.purebit.engine.Engine
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Sits between the decoder and Android's audio output. Media3's own effect hooks only take
 * 16-bit audio, which would throw away part of a 24-bit file, so the chain runs here instead
 * and hands 32-bit float onward.
 */
@UnstableApi
class TuningSink(sink: AudioSink, private val onConfigured: (Format) -> Unit) : ForwardingAudioSink(sink) {

    private var chain: DspChain? = null
    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var rate = 0
    private var bytesPerFrame = 0

    private var work = DoubleArray(0)
    private var out: ByteBuffer = empty()
    private var source: ByteBuffer? = null

    // MP3/AAC files carry silent padding at both ends; dropping it keeps albums gapless.
    private var skipFrames = 0
    private var padFrames = 0
    private var held = DoubleArray(0)
    private var heldFrames = 0

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        if (inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW) {
            chain = null
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        encoding = inputFormat.pcmEncoding
        if (chain == null || rate != inputFormat.sampleRate || channels != inputFormat.channelCount) {
            chain = DspChain(inputFormat.sampleRate, inputFormat.channelCount)
        }
        rate = inputFormat.sampleRate
        channels = inputFormat.channelCount
        bytesPerFrame = channels * sampleBytes(encoding)
        skipFrames = inputFormat.encoderDelay.coerceAtLeast(0)
        padFrames = inputFormat.encoderPadding.coerceAtLeast(0)
        held = DoubleArray(padFrames * channels)
        heldFrames = 0
        source = null
        onConfigured(inputFormat)
        val floats = inputFormat.buildUpon()
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setEncoderDelay(0)
            .setEncoderPadding(0)
            .build()
        super.configure(floats, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val dsp = chain ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (source !== buffer) {
            render(dsp, buffer)
            source = buffer
        }
        if (out.hasRemaining() && !super.handleBuffer(out, presentationTimeUs, encodedAccessUnitCount)) return false
        buffer.position(buffer.limit())
        source = null
        return true
    }

    private fun render(dsp: DspChain, buffer: ByteBuffer) {
        var frames = buffer.remaining() / bytesPerFrame
        val skip = minOf(skipFrames, frames)
        skipFrames -= skip
        frames -= skip
        val total = heldFrames + frames
        if (work.size < total * channels) work = DoubleArray(total * channels)

        held.copyInto(work, 0, 0, heldFrames * channels)
        read(buffer, buffer.position() + skip * bytesPerFrame, work, heldFrames * channels, frames * channels)

        val send = (total - padFrames).coerceAtLeast(0)
        heldFrames = total - send
        work.copyInto(held, 0, send * channels, total * channels)

        dsp.update(Engine.spec.value)
        dsp.process(work, send)

        val bytes = send * channels * 4
        // The sink keeps a reference to a buffer until it is fully written, and it has been by now.
        if (out.capacity() < bytes) out = ByteBuffer.allocateDirect(bytes * 2).order(ByteOrder.nativeOrder())
        out.clear()
        for (i in 0 until send * channels) out.putFloat(work[i].toFloat())
        out.flip()
    }

    private fun read(b: ByteBuffer, from: Int, to: DoubleArray, at: Int, count: Int) {
        val order = b.order()
        b.order(ByteOrder.LITTLE_ENDIAN)
        var p = from
        when (encoding) {
            C.ENCODING_PCM_16BIT -> for (i in 0 until count) {
                to[at + i] = b.getShort(p) / 32768.0
                p += 2
            }
            C.ENCODING_PCM_24BIT -> for (i in 0 until count) {
                val v = (b.get(p).toInt() and 0xff) or
                    ((b.get(p + 1).toInt() and 0xff) shl 8) or (b.get(p + 2).toInt() shl 16)
                to[at + i] = v / 8388608.0
                p += 3
            }
            C.ENCODING_PCM_32BIT -> for (i in 0 until count) {
                to[at + i] = b.getInt(p) / 2147483648.0
                p += 4
            }
            C.ENCODING_PCM_FLOAT -> for (i in 0 until count) {
                to[at + i] = b.getFloat(p).toDouble()
                p += 4
            }
            C.ENCODING_PCM_8BIT -> for (i in 0 until count) {
                to[at + i] = ((b.get(p).toInt() and 0xff) - 128) / 128.0
                p += 1
            }
            else -> to.fill(0.0, at, at + count)
        }
        b.order(order)
    }

    override fun flush() {
        clear()
        super.flush()
    }

    override fun reset() {
        clear()
        super.reset()
    }

    private fun clear() {
        source = null
        heldFrames = 0
        out = empty()
        chain?.reset()
    }

    companion object {
        private fun empty(): ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

        fun sampleBytes(encoding: Int) = when (encoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
    }
}
