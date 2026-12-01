package com.dsh.e1pen.protocol

import java.io.ByteArrayOutputStream

/**
 * E1 帧编解码。
 *
 * 命令帧: [0x01][cmd 2B LE][参数...]  每个参数 1/2/4 字节小端顺序拼接
 * 数据帧: [0x05][sessionId 4B][offset 4B][size 1B][db 1B][dbMax 1B][degrees 2B][10 x amp 1B]
 */
object E1Codec {

    const val TYPE_CMD = 0x01
    const val TYPE_DATA = 0x05

    data class Param(val value: Int, val size: Int) {
        init {
            require(size == 1 || size == 2 || size == 4) { "param size must be 1/2/4" }
        }
    }

    fun frame(cmd: Int, vararg params: Param): ByteArray {
        val out = ByteArrayOutputStream(3 + params.sumOf { it.size })
        out.write(TYPE_CMD)
        out.write(cmd and 0xFF)
        out.write((cmd ushr 8) and 0xFF)
        for (p in params) {
            for (i in 0 until p.size) {
                out.write((p.value ushr (8 * i)) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    fun rawFrame(cmd: Int, body: ByteArray): ByteArray {
        val out = ByteArray(3 + body.size)
        out[0] = TYPE_CMD.toByte()
        out[1] = (cmd and 0xFF).toByte()
        out[2] = ((cmd ushr 8) and 0xFF).toByte()
        body.copyInto(out, 3)
        return out
    }

    fun u16(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

    fun u32(bytes: ByteArray, off: Int): Long =
        (bytes[off].toLong() and 0xFF) or
            ((bytes[off + 1].toLong() and 0xFF) shl 8) or
            ((bytes[off + 2].toLong() and 0xFF) shl 16) or
            ((bytes[off + 3].toLong() and 0xFF) shl 24)

    fun i32(bytes: ByteArray, off: Int): Int = u32(bytes, off).toInt()

    fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    fun leBytes(value: Int, size: Int): ByteArray =
        ByteArray(size) { i -> ((value ushr (8 * i)) and 0xFF).toByte() }
}
