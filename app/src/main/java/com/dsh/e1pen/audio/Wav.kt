package com.dsh.e1pen.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 极简 WAV 解码 + 重采样到 16k 单声道。
 * - 支持 PCM 8/16/24/32bit、IEEE float32、WAVE_FORMAT_EXTENSIBLE
 * - 大文件用流式读取（按块重采样，块边界会有 <1 样本的误差，对 ASR 无影响）
 * - 支持 InputStream（SAF 的 U 盘 URI 可直接流式转写，无需先拷贝整个文件）
 */
object Wav {

    data class Pcm(val samples: ShortArray, val sampleRate: Int)

    private data class Info(
        val dataOff: Int,
        val dataLen: Int,
        val format: Int,
        val channels: Int,
        val sampleRate: Int,
        val bits: Int
    ) {
        val bps: Int get() = bits / 8
        val bytesPerFrame: Int get() = bps * channels
    }

    fun read(file: File, targetRate: Int = 16000): Pcm {
        val bytes = file.readBytes()
        val info = parseHeader(bytes)
        return Pcm(decodeMono(bytes, info, targetRate), targetRate)
    }

    fun stream(file: File, targetRate: Int = 16000, blockFrames: Int = 16384): Flow<ShortArray> =
        stream(file.inputStream(), targetRate, blockFrames)

    /** 流式解码：每次 emit 一块 16k 单声道 PCM。 */
    fun stream(
        input: InputStream,
        targetRate: Int = 16000,
        blockFrames: Int = 16384
    ): Flow<ShortArray> = flow {
        val head = ByteArray(65536)
        var read = 0
        while (read < head.size) {
            val n = input.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
        val info = parseHeader(head.copyOf(read))
        require(info.dataOff <= read) { "WAV 头部不完整" }
        val bpf = info.bytesPerFrame
        // dataLen<=0 视为未知长度（以 EOF 为准）
        var remaining = if (info.dataLen <= 0) Long.MAX_VALUE else (info.dataLen / bpf).toLong()
        var pending = head.copyOfRange(info.dataOff, read)
        var eof = false
        while (remaining > 0 && !eof) {
            val want = minOf(blockFrames.toLong(), remaining).toInt()
            if (want <= 0) break
            val buf = ByteArray(want * bpf)
            var have = minOf(pending.size, buf.size)
            pending.copyInto(buf, 0, 0, have)
            pending = ByteArray(0)
            while (have < buf.size) {
                val n = input.read(buf, have, buf.size - have)
                if (n < 0) {
                    eof = true
                    break
                }
                have += n
            }
            if (have <= 0) break
            val frames = have / bpf
            if (frames <= 0) break
            val mono = FloatArray(frames)
            var o = 0
            for (i in 0 until frames) {
                var acc = 0f
                for (c in 0 until info.channels) {
                    acc += sampleAt(buf, o, info.bps, info.format)
                    o += info.bps
                }
                mono[i] = acc / info.channels
            }
            emit(resample(mono, info.sampleRate, targetRate))
            remaining -= frames
        }
    }.flowOn(Dispatchers.IO)

    private fun decodeMono(data: ByteArray, info: Info, targetRate: Int): ShortArray {
        val frames = minOf(
            info.dataLen / info.bytesPerFrame,
            ((data.size - info.dataOff).coerceAtLeast(0)) / info.bytesPerFrame
        )
        if (frames <= 0) return ShortArray(0)
        val mono = FloatArray(frames)
        var o = info.dataOff
        for (i in 0 until frames) {
            var acc = 0f
            for (c in 0 until info.channels) {
                acc += sampleAt(data, o, info.bps, info.format)
                o += info.bps
            }
            mono[i] = acc / info.channels
        }
        return resample(mono, info.sampleRate, targetRate)
    }

    private fun resample(mono: FloatArray, srcRate: Int, targetRate: Int): ShortArray {
        if (mono.isEmpty()) return ShortArray(0)
        if (srcRate == targetRate) {
            return ShortArray(mono.size) { (mono[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
        }
        val outCount = (mono.size.toLong() * targetRate / srcRate).toInt().coerceAtLeast(1)
        val ratio = srcRate.toDouble() / targetRate
        val out = ShortArray(outCount)
        for (i in 0 until outCount) {
            val src = i * ratio
            val i0 = src.toInt().coerceIn(0, mono.size - 1)
            val i1 = (i0 + 1).coerceAtMost(mono.size - 1)
            val frac = (src - i0).toFloat()
            val v = mono[i0] * (1f - frac) + mono[i1] * frac
            out[i] = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return out
    }

    private fun parseHeader(data: ByteArray): Info {
        require(data.size > 44) { "不是有效的 WAV 文件" }
        require(String(data, 0, 4, Charsets.US_ASCII) == "RIFF") { "不是 RIFF 文件" }
        require(String(data, 8, 4, Charsets.US_ASCII) == "WAVE") { "不是 WAVE 文件" }
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var fmtOff = -1
        var dataOff = -1
        var dataLen = 0
        while (pos + 8 <= data.size) {
            val id = String(data, pos, 4, Charsets.US_ASCII)
            val size = buf.getInt(pos + 4)
            if (size < 0) break
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    if (body + size > data.size) break
                    fmtOff = body
                }
                // data 块可能远超头部缓冲区，只记录偏移和长度，不要求内容已读入
                "data" -> {
                    dataOff = body
                    dataLen = size
                    break
                }
            }
            pos = body + size + (size and 1)
        }
        require(fmtOff >= 0 && dataOff >= 0) { "WAV 缺少 fmt/data 块" }
        var format = buf.getShort(fmtOff).toInt() and 0xFFFF
        val channels = buf.getShort(fmtOff + 2).toInt() and 0xFFFF
        val sampleRate = buf.getInt(fmtOff + 4)
        val bits = buf.getShort(fmtOff + 14).toInt() and 0xFFFF
        if (format == 0xFFFE && fmtOff + 26 <= data.size) {
            format = buf.getShort(fmtOff + 24).toInt() and 0xFFFF
        }
        require(channels in 1..8) { "声道数异常: $channels" }
        require(sampleRate > 0) { "采样率异常: $sampleRate" }
        require(bits in setOf(8, 16, 24, 32)) { "位深不支持: $bits" }
        return Info(dataOff, dataLen, format, channels, sampleRate, bits)
    }

    private fun sampleAt(b: ByteArray, off: Int, bps: Int, format: Int): Float = when (bps) {
        1 -> ((b[off].toInt() and 0xFF) - 128) / 128f
        2 -> (((b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)).toShort()) / 32768f
        3 -> {
            val v = (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16)
            val signed = (v shl 8) shr 8
            signed / 8388608f
        }
        else -> {
            val v = (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or
                ((b[off + 3].toInt() and 0xFF) shl 24)
            if (format == 3) Float.fromBits(v) else v / 2147483648f
        }
    }
}
