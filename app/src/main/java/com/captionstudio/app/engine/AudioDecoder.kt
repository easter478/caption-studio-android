package com.captionstudio.app.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.floor

/** Decodes a video's sound track to 16 kHz mono floats, the input whisper.cpp wants. */
object AudioDecoder {
    private const val OUT_RATE = 16000

    private class FloatList {
        var data = FloatArray(1 shl 16)
        var size = 0
        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = v
        }
        fun toArray() = data.copyOf(size)
    }

    fun decode16k(ctx: Context, uri: Uri, isCancelled: () -> Boolean, onProgress: (Float) -> Unit): FloatArray {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        val track = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { ex.release(); throw IOException("This video has no sound.") }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var floatPcm = false

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(fmt, null, null, 0)
        codec.start()

        val out = FloatList()
        var t = 0.0          // next output sample position, in input samples
        var inBase = 0L      // global index of the first sample of the current chunk
        var prev = 0f
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (isCancelled()) throw IOException("cancelled")
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            if (durUs > 0) onProgress((ex.sampleTime.toFloat() / durUs).coerceIn(0f, 1f))
                            ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    oi >= 0 -> {
                        if (info.size > 0) {
                            val bb = codec.getOutputBuffer(oi)!!.order(ByteOrder.nativeOrder())
                            bb.position(info.offset); bb.limit(info.offset + info.size)
                            val mono: FloatArray
                            if (floatPcm) {
                                val fb = bb.asFloatBuffer()
                                val frames = fb.remaining() / channels
                                mono = FloatArray(frames) { f -> var s = 0f; for (c in 0 until channels) s += fb.get(f * channels + c); s / channels }
                            } else {
                                val sb = bb.asShortBuffer()
                                val frames = sb.remaining() / channels
                                mono = FloatArray(frames) { f -> var s = 0f; for (c in 0 until channels) s += sb.get(f * channels + c); s / channels / 32768f }
                            }
                            val k = mono.size
                            if (k > 0) {
                                val step = rate.toDouble() / OUT_RATE
                                while (t <= inBase + k - 1) {
                                    val i = t - inBase
                                    val i0 = floor(i).toInt()
                                    val frac = (i - i0).toFloat()
                                    val a = if (i0 < 0) prev else mono[i0]
                                    val b = mono[minOf(i0 + 1, k - 1).coerceAtLeast(0)]
                                    out.add(a + (b - a) * frac)
                                    t += step
                                }
                                inBase += k
                                prev = mono[k - 1]
                            }
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            ex.release()
        }
        return out.toArray()
    }
}
