package com.mucephei.app.util

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

object AudioUtils {
    private const val TARGET_RATE = 16000

    /**
     * Decodes an audio file to the 16 kHz mono floats speech models want, as cheaply as possible:
     * PCM is collected in one growing byte stream (not a boxed list), the real output format of the
     * decoder is used for rate and channel count, resampling is linear instead of nearest-sample,
     * and silence at the start and end is cut off so the transcription model has less to chew through.
     */
    fun decodeAudioToFloatArray(context: Context, audioUri: Uri): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, audioUri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: continue).startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex == -1 || format == null) throw IllegalArgumentException("No audio track found in file")
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: "audio/mp4"
            var sampleRate = runCatching { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(TARGET_RATE)
            var channels = runCatching { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(1)
            val durationUs = runCatching { format.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            // Pre-size the stream from the duration (16-bit PCM) so it rarely has to grow.
            val expected = if (durationUs > 0) (durationUs / 1_000_000.0 * sampleRate * channels * 2).toLong() else 1L shl 20
            val pcm = ByteArrayOutputStream(expected.coerceIn(1L shl 16, 256L shl 20).toInt())
            val scratch = ByteArray(64 * 1024)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inId = decoder.dequeueInputBuffer(5_000L)
                    if (inId >= 0) {
                        val buf = decoder.getInputBuffer(inId)
                        val size = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (size < 0) {
                            decoder.queueInputBuffer(inId, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inId, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outId = decoder.dequeueOutputBuffer(info, 5_000L)
                when {
                    outId == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // The decoder is the authority on what it actually produces.
                        val out = decoder.outputFormat
                        sampleRate = runCatching { out.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(sampleRate)
                        channels = runCatching { out.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(channels)
                    }
                    outId >= 0 -> {
                        val out = decoder.getOutputBuffer(outId)
                        if (out != null && info.size > 0) {
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            while (out.hasRemaining()) {
                                val n = minOf(out.remaining(), scratch.size)
                                out.get(scratch, 0, n)
                                pcm.write(scratch, 0, n)
                            }
                        }
                        decoder.releaseOutputBuffer(outId, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }

            val bytes = pcm.toByteArray()
            val shorts = ShortArray(bytes.size / 2)
            java.nio.ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            return trimSilence(toMonoResampled(shorts, sampleRate, channels.coerceAtLeast(1)))
        } catch (e: Exception) {
            e.printStackTrace()
            return FloatArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Mixes to mono and resamples to 16 kHz with linear interpolation, in one pass and one allocation. */
    private fun toMonoResampled(input: ShortArray, sampleRate: Int, channels: Int): FloatArray {
        val frames = input.size / channels
        if (frames == 0) return FloatArray(0)
        val inv = 1f / (32768f * channels)
        fun mono(frame: Int): Float {
            var sum = 0
            val base = frame * channels
            for (c in 0 until channels) sum += input[base + c]
            return sum * inv
        }
        if (sampleRate <= 0 || sampleRate == TARGET_RATE) {
            return FloatArray(frames) { mono(it) }
        }
        val step = sampleRate.toDouble() / TARGET_RATE
        val outSize = (frames / step).toInt()
        val out = FloatArray(outSize)
        for (i in 0 until outSize) {
            val pos = i * step
            val i0 = pos.toInt().coerceAtMost(frames - 1)
            val i1 = (i0 + 1).coerceAtMost(frames - 1)
            val frac = (pos - i0).toFloat()
            val a = mono(i0)
            out[i] = a + (mono(i1) - a) * frac
        }
        return out
    }

    /** Cuts quiet stretches off both ends (keeping a little lead-in/out), so no time is spent transcribing nothing. */
    private fun trimSilence(samples: FloatArray): FloatArray {
        if (samples.size < TARGET_RATE) return samples
        val frame = TARGET_RATE / 50 // 20 ms
        fun loud(start: Int): Boolean {
            var peak = 0f
            val end = minOf(start + frame, samples.size)
            for (i in start until end) peak = maxOf(peak, abs(samples[i]))
            return peak > 0.012f
        }
        var first = 0
        while (first < samples.size - frame && !loud(first)) first += frame
        var last = samples.size - frame
        while (last > first && !loud(last)) last -= frame
        val lead = (0.25f * TARGET_RATE).roundToInt()
        val from = (first - lead).coerceAtLeast(0)
        val to = (last + frame + lead).coerceAtMost(samples.size)
        return if (to - from >= samples.size * 9 / 10) samples else samples.copyOfRange(from, to)
    }
}
