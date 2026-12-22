package com.mawaqiti.chatgptnative

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * On-device acoustic feature extraction. Audio never leaves the device in this stage.
 * The resulting measurements are sent as text to the already-selected chat model.
 * This does NOT claim human-level emotion or aesthetic judgement.
 */
object AudioFeatureAnalyzer {
    // Shared by all audio attachments; runs on the background executor, never on the UI thread.
    fun analyze(file: File): String {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    format = candidate
                    break
                }
            }
            if (track < 0 || format == null) throw IllegalArgumentException("لم يُعثر على مسار صوت داخل الملف")
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: error("ترميز صوت غير معروف")
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val samples = ArrayList<Short>(1_000_000)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val deadline = System.currentTimeMillis() + 90_000L
            while (!outputDone && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val input = decoder.getInputBuffer(index)!!
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = decoder.outputFormat
                        if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    }
                    outIndex >= 0 -> {
                        val buffer = decoder.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val view = buffer.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val count = view.remaining().coerceAtMost(8_000_000 - samples.size)
                            repeat(count) { samples.add(view.get()) }
                        }
                        outputDone = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        decoder.releaseOutputBuffer(outIndex, false)
                        if (samples.size >= 8_000_000) outputDone = true
                    }
                }
            }
            if (System.currentTimeMillis() >= deadline) throw IllegalArgumentException("استغرق فك ترميز الصوت وقتاً أطول من المسموح")
            if (samples.isEmpty()) throw IllegalArgumentException("تعذر فك ترميز هذا الملف الصوتي على الجهاز")
            return summarize(samples.toShortArray(), sampleRate, channels)
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun summarize(raw: ShortArray, rate: Int, channels: Int): String {
        val mono = if (channels == 1) raw else ShortArray(raw.size / channels) { i ->
            var sum = 0L
            for (c in 0 until channels) sum += raw[i * channels + c].toLong()
            (sum / channels).toShort()
        }
        if (mono.size < rate / 4) throw IllegalArgumentException("التسجيل قصير جداً للتحليل")
        val duration = mono.size.toDouble() / rate
        var sumSq = 0.0
        var peak = 0
        var crossings = 0
        var active = 0
        var previous = mono[0].toInt()
        for (v0 in mono) {
            val v = v0.toInt()
            val a = abs(v)
            peak = max(peak, a)
            sumSq += v.toDouble() * v
            if ((v >= 0) != (previous >= 0)) crossings++
            if (a > 500) active++
            previous = v
        }
        val rms = sqrt(sumSq / mono.size)
        val rmsDb = 20.0 * log10((rms / 32768.0).coerceAtLeast(1e-8))
        val peakDb = 20.0 * log10((peak / 32768.0).coerceAtLeast(1e-8))
        val zcr = crossings.toDouble() / mono.size
        val activeRatio = active.toDouble() / mono.size
        val pitch = estimatePitch(mono, rate)
        val voiceBand = when {
            pitch <= 0 -> "تعذر تقدير التردد الأساسي بثقة"
            pitch < 140 -> "تردد أساسي منخفض نسبياً"
            pitch < 220 -> "تردد أساسي متوسط"
            else -> "تردد أساسي مرتفع نسبياً"
        }
        val clipping = mono.count { abs(it.toInt()) >= 32700 }.toDouble() / mono.size
        return buildString {
            appendLine("تحليل صوتي آلي محلي (قياسات إشارة، وليس حكماً بشرياً على جمال الصوت):")
            appendLine("المدة: %.1f ثانية".format(java.util.Locale.US, duration))
            appendLine("معدل العينة: $rate Hz؛ القنوات: $channels")
            appendLine("متوسط مستوى الإشارة RMS: %.1f dBFS".format(java.util.Locale.US, rmsDb))
            appendLine("قمة الإشارة: %.1f dBFS".format(java.util.Locale.US, peakDb))
            appendLine("نسبة المقاطع النشطة تقريبياً: %.1f%%".format(java.util.Locale.US, activeRatio * 100))
            appendLine("معدل عبور الصفر: %.4f".format(java.util.Locale.US, zcr))
            appendLine("قص/تشبع رقمي محتمل: %.3f%%".format(java.util.Locale.US, clipping * 100))
            appendLine("التردد الأساسي التقريبي: " + if (pitch > 0) "%.1f Hz (%s)".format(java.util.Locale.US, pitch, voiceBand) else voiceBand)
            appendLine("تعليمات التحليل: استخدم هذه القياسات لوصف مستوى الصوت وطبقته واستقراره المحتمل. لا تستنتج الجمال أو الشخصية أو الحالة النفسية كحقائق من هذه الأرقام وحدها. اشرح حدود القياس واطلب عينة كلام واضحة إذا لزم.")
        }
    }

    private fun estimatePitch(samples: ShortArray, rate: Int): Double {
        val frame = minOf(samples.size, rate / 20)
        if (frame < 256) return -1.0
        val minLag = (rate / 400).coerceAtLeast(1)
        val maxLag = (rate / 65).coerceAtMost(frame / 2)
        var bestLag = -1
        var best = 0.0
        val start = (samples.size - frame) / 2
        for (lag in minLag..maxLag) {
            var corr = 0.0
            var e1 = 0.0
            var e2 = 0.0
            var i = 0
            while (i < frame - lag) {
                val a = samples[start + i].toDouble()
                val b = samples[start + i + lag].toDouble()
                corr += a * b
                e1 += a * a
                e2 += b * b
                i++
            }
            val norm = corr / sqrt((e1 * e2).coerceAtLeast(1.0))
            if (norm > best) { best = norm; bestLag = lag }
        }
        return if (bestLag > 0 && best > 0.55) rate.toDouble() / bestLag else -1.0
    }
}
