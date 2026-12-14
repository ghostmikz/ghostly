package com.ghostmikz.ghostly.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * The music as it reaches the output, for the player's visualizer. Each player's
 * output carries a [Tap]; nothing is copied unless a visualizer is listening.
 */
object Spectrum {
    private val listeners = AtomicInteger(0)
    val listening: Boolean get() = listeners.get() > 0

    fun listen() { listeners.incrementAndGet() }
    fun stopListening() { listeners.updateAndGet { (it - 1).coerceAtLeast(0) } }

    val taps = CopyOnWriteArrayList<Tap>()

    /**
     * The latest [out].size samples each playing output is sounding right now,
     * passed to [use] with that output's volume and sample rate.
     */
    inline fun forEachSounding(out: FloatArray, use: (samples: FloatArray, volume: Float, sampleRate: Int) -> Unit) {
        for (tap in taps) {
            val rate = tap.read(out)
            if (rate > 0) use(out, tap.volume, rate)
        }
    }

    /**
     * Mono samples tagged with their media time. Written from the playback thread,
     * read from the UI thread, so both sides take the lock (briefly).
     */
    class Tap {
        private var sampleRate = 0
        private var ring = FloatArray(0)
        private var head = 0
        private var count = 0
        /** Media time of the next sample to be written. */
        private var headUs = Long.MIN_VALUE

        private var anchorUs = Long.MIN_VALUE
        private var anchorNanos = 0L
        @Volatile var playing = false
        @Volatile var volume = 1f

        @Synchronized
        fun configure(rate: Int) {
            if (rate != sampleRate || ring.isEmpty()) {
                sampleRate = rate
                ring = FloatArray(Integer.highestOneBit((rate * 3 / 2).coerceAtLeast(1)) shl 1)
            }
            clearLocked()
        }

        @Synchronized
        fun clear() = clearLocked()

        private fun clearLocked() {
            head = 0
            count = 0
            headUs = Long.MIN_VALUE
            anchorUs = Long.MIN_VALUE
        }

        /** Where the output's playhead is, as the player last asked it. Both values change together. */
        @Synchronized
        fun anchor(positionUs: Long) {
            anchorUs = positionUs
            anchorNanos = System.nanoTime()
        }

        @Synchronized
        fun write(src: ByteBuffer, from: Int, bytes: Int, encoding: Int, channels: Int, startUs: Long) {
            val rate = sampleRate
            if (rate <= 0 || channels <= 0 || ring.isEmpty()) return
            val sampleBytes = bytesPerSample(encoding)
            val frames = bytes / (sampleBytes * channels)
            if (frames <= 0) return
            // A jump in time (a seek the output didn't flush for): start over.
            if (headUs != Long.MIN_VALUE && kotlin.math.abs(startUs - headUs) > DISCONTINUITY_US) {
                head = 0
                count = 0
            }
            val buf = src.duplicate().order(ByteOrder.nativeOrder())
            val mask = ring.size - 1
            var at = from
            for (f in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) {
                    sum += sample(buf, at, encoding)
                    at += sampleBytes
                }
                ring[head] = sum / channels
                head = (head + 1) and mask
            }
            count = (count + frames).coerceAtMost(ring.size)
            headUs = startUs + frames * 1_000_000L / rate
        }

        /**
         * Fills [out] with the samples ending where the listener is now; returns
         * the sample rate, or 0 when there is nothing to show.
         */
        @Synchronized
        fun read(out: FloatArray): Int {
            val rate = sampleRate
            val anchor = anchorUs
            if (!playing || rate <= 0 || anchor == Long.MIN_VALUE || headUs == Long.MIN_VALUE) return 0
            val nowUs = anchor + (System.nanoTime() - anchorNanos) / 1_000
            val behind = ((headUs - nowUs) * rate / 1_000_000L).coerceAtLeast(0L)
            if (behind + out.size > count) return 0
            val mask = ring.size - 1
            var i = (head - behind.toInt() - out.size) and mask
            for (k in out.indices) {
                out[k] = ring[i]
                i = (i + 1) and mask
            }
            return rate
        }

        private fun sample(buf: ByteBuffer, at: Int, encoding: Int): Float = when (encoding) {
            C.ENCODING_PCM_16BIT -> buf.getShort(at) / 32768f
            C.ENCODING_PCM_FLOAT -> buf.getFloat(at)
            C.ENCODING_PCM_32BIT -> buf.getInt(at) / 2147483648f
            C.ENCODING_PCM_24BIT -> {
                val v = (buf.get(at).toInt() and 0xFF) or ((buf.get(at + 1).toInt() and 0xFF) shl 8) or (buf.get(at + 2).toInt() shl 16)
                v / 8388608f
            }
            C.ENCODING_PCM_8BIT -> ((buf.get(at).toInt() and 0xFF) - 128) / 128f
            else -> 0f
        }
    }

    internal fun bytesPerSample(encoding: Int) = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    private const val DISCONTINUITY_US = 50_000L
}

/**
 * Wraps a player's audio output and hands the decoded music to a [Spectrum.Tap],
 * ahead of every output path (normal, float and bit-perfect alike). The audio
 * itself passes through untouched.
 */
@OptIn(UnstableApi::class)
class SpectrumTapSink(sink: AudioSink, private val onFormat: (androidx.media3.common.Format) -> Unit = {}) : ForwardingAudioSink(sink) {
    private val tap = Spectrum.Tap().also { Spectrum.taps += it }
    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var sampleRate = 0
    private var lastBuffer: ByteBuffer? = null
    private var lastPresentationUs = 0L
    private var framesDone = 0L

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        super.configure(audioSinkConfig)
        val format = audioSinkConfig.format
        onFormat(format)
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW && Spectrum.bytesPerSample(format.pcmEncoding) > 0) {
            encoding = format.pcmEncoding
            channels = format.channelCount
            sampleRate = format.sampleRate
            tap.configure(sampleRate)
        } else {
            encoding = C.ENCODING_INVALID
            tap.clear()
        }
        lastBuffer = null
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val listening = Spectrum.listening && encoding != C.ENCODING_INVALID
        val before = buffer.position()
        val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (listening) {
            if (buffer !== lastBuffer || presentationTimeUs != lastPresentationUs) {
                lastBuffer = buffer
                lastPresentationUs = presentationTimeUs
                framesDone = 0
            }
            val after = buffer.position()
            val end = if (done && after == before) buffer.limit() else after
            val bytes = end - before
            if (bytes > 0 && sampleRate > 0) {
                tap.write(buffer, before, bytes, encoding, channels, presentationTimeUs + framesDone * 1_000_000L / sampleRate)
                framesDone += bytes / (Spectrum.bytesPerSample(encoding) * channels)
            }
        }
        if (done) lastBuffer = null
        return done
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val position = super.getCurrentPositionUs(sourceEnded)
        if (position != AudioSink.CURRENT_POSITION_NOT_SET) tap.anchor(position)
        return position
    }

    override fun play() {
        super.play()
        tap.playing = true
    }

    override fun pause() {
        tap.playing = false
        super.pause()
    }

    override fun setVolume(volume: Float) {
        super.setVolume(volume)
        tap.volume = volume
    }

    override fun flush() {
        super.flush()
        tap.clear()
        lastBuffer = null
    }

    override fun reset() {
        tap.playing = false
        super.reset()
        tap.clear()
        lastBuffer = null
    }

    override fun release() {
        super.release()
        Spectrum.taps -= tap
    }
}
