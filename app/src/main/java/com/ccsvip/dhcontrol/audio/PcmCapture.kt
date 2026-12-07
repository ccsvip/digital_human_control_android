package com.ccsvip.dhcontrol.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 输出 16 kHz、单声道、s16le PCM，每片 3200 字节（100 ms）。
 * 与网页 audioCapture.ts 交给 /ws/realtime/ 的二进制帧一致。
 */
class PcmCapture(
    private val onChunk: (ByteArray) -> Unit,
) {
    private val targetRate = 16_000
    private val chunkSamples = 1_600
    @Volatile private var stopped = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null

    fun start() {
        val created = open(targetRate) ?: open(48_000) ?: open(44_100)
            ?: throw IllegalStateException("没有找到可用的麦克风")
        record = created
        val sourceRate = created.sampleRate
        thread = Thread({
            val bytes = ByteArray(max(created.bufferSizeInFrames, 2048) * 2)
            val pending = ArrayList<Int>(chunkSamples * 2)
            try {
                created.startRecording()
                while (!stopped) {
                    val read = created.read(bytes, 0, bytes.size)
                    if (read <= 0) continue
                    downsample(bytes, read, sourceRate, pending)
                    while (pending.size >= chunkSamples) emit(pending, chunkSamples)
                }
                if (pending.isNotEmpty()) emit(pending, pending.size)
            } finally {
                runCatching { created.stop() }
                created.release()
            }
        }, "pcm-capture").also { it.start() }
    }

    fun stop() {
        stopped = true
    }

    private fun open(rate: Int): AudioRecord? {
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return null
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            max(min, 3200 * 4),
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return null
        }
        return recorder
    }

    private fun downsample(bytes: ByteArray, length: Int, sourceRate: Int, pending: MutableList<Int>) {
        val sampleCount = length / 2
        if (sourceRate == targetRate) {
            for (i in 0 until sampleCount) pending += shortAt(bytes, i)
            return
        }
        val ratio = sourceRate.toDouble() / targetRate
        val outCount = kotlin.math.floor(sampleCount / ratio).toInt()
        for (i in 0 until outCount) {
            val start = kotlin.math.floor(i * ratio).toInt()
            val end = max(start + 1, kotlin.math.floor((i + 1) * ratio).toInt())
            var sum = 0.0
            for (j in start until min(end, sampleCount)) sum += shortAt(bytes, j) / 32768.0
            val value = (sum / (end - start)).coerceIn(-1.0, 1.0)
            pending += if (value < 0) (value * 0x8000).roundToInt() else (value * 0x7fff).roundToInt()
        }
    }

    private fun shortAt(bytes: ByteArray, index: Int): Int {
        val lo = bytes[index * 2].toInt() and 0xff
        val hi = bytes[index * 2 + 1].toInt()
        return (hi shl 8) or lo
    }

    private fun emit(pending: MutableList<Int>, count: Int) {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val sample = pending[i].coerceIn(-32768, 32767)
            out[i * 2] = (sample and 0xff).toByte()
            out[i * 2 + 1] = ((sample shr 8) and 0xff).toByte()
        }
        repeat(count) { pending.removeAt(0) }
        onChunk(out)
    }
}
