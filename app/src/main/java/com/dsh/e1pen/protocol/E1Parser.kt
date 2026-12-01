package com.dsh.e1pen.protocol

/**
 * E1 上行帧解析。长度下限对应 APK 中的 `a(bArr, minLen, name)` 检查（按整帧长度）。
 */
object E1Parser {

    private val MIN_LEN = mapOf(
        1 to 7,
        2 to 64,
        3 to 10,
        20 to 13,
        21 to 13,
        22 to 13,
        23 to 13,
        24 to 13,
        35 to 7,
        36 to 8,
        37 to 4,
        38 to 4,
        39 to 1
    )

    fun parse(data: ByteArray): E1Event? {
        if (data.size < 3) return null
        return when (data[0].toInt() and 0xFF) {
            E1Codec.TYPE_CMD -> parseCommand(data)
            else -> null
        }
    }

    private fun parseCommand(data: ByteArray): E1Event {
        val cmd = E1Codec.u16(data, 1)
        val min = MIN_LEN[cmd] ?: 0
        if (data.size < min) return E1Event.Unknown(cmd, data.copyOfRange(3, data.size))
        val p = 3 // 载荷起始（帧内偏移）
        return when (cmd) {
            1 -> E1Event.HandshakeCnf(
                status = data[p].toInt() and 0xFF,
                protoVersion = E1Codec.u16(data, p + 1),
                timezone = data[p + 3].toInt() and 0xFF
            )

            2 -> {
                val snBytes = data.copyOfRange(p, p + 56)
                val sn = snBytes.takeWhile { it.toInt() != 0 }
                    .toByteArray()
                    .toString(Charsets.UTF_8)
                E1Event.SsnCnf(
                    sn = sn,
                    versionFlag = (data[p + 56].toInt() and 0xFF).toChar(),
                    version = (data[p + 57].toInt() and 0xFF) or
                        ((data[p + 58].toInt() and 0xFF) shl 8) or
                        ((data[p + 59].toInt() and 0xFF) shl 16),
                    bound = data[p + 60].toInt() == 1
                )
            }

            3 -> E1Event.StateCnf(
                state = E1Codec.i32(data, p),
                uDisk = data[p + 4].toInt() != 0,
                privacy = data[p + 5].toInt() != 0,
                keyState = data[p + 6].toInt() and 0xFF
            )

            20, 21, 22, 24 -> {
                val sid = E1Codec.i32(data, p)
                val scene = data[p + 4].toInt() and 0xFF
                val start = E1Codec.u32(data, p + 5)
                val status = data[p + 9].toInt() and 0xFF
                when (cmd) {
                    20 -> E1Event.RecordStartInd(sid, scene, start, status)
                    21 -> E1Event.RecordPauseCnf(sid, scene, start, status)
                    22 -> E1Event.RecordResumeCnf(sid, scene, start, status)
                    else -> E1Event.RecordStartCnf(sid, scene, if (start < 1600) 0 else start, status)
                }
            }

            23 -> E1Event.RecordStopInd(
                sessionId = E1Codec.i32(data, p),
                reason = data[p + 4].toInt() and 0xFF,
                fileExist = data[p + 5].toInt() != 0,
                fileSize = E1Codec.i32(data, p + 6)
            )

            35 -> E1Event.SettingsCnf(
                listOf(
                    data[p].toInt() and 0xFF,
                    data[p + 1].toInt() and 0xFF,
                    data[p + 2].toInt() and 0xFF,
                    data[p + 3].toInt() and 0xFF
                )
            )

            36 -> E1Event.SyncDbInd(
                value = E1Codec.i32(data, p),
                flag = data[p + 4].toInt() and 0xFF
            )

            37 -> E1Event.MarkAddInd(data[p].toInt() and 0xFF)
            38 -> E1Event.MarkAddCnf(data[p].toInt() and 0xFF)
            39 -> E1Event.CancelConnection
            else -> E1Event.Unknown(cmd, data.copyOfRange(p, data.size))
        }
    }

    /** type=5 电平/波形包。 */
    fun parseLevel(data: ByteArray): LevelPacket? {
        if (data.size < 14) return null
        if ((data[0].toInt() and 0xFF) != E1Codec.TYPE_DATA) return null
        val ampCount = minOf(10, data.size - 14)
        val amps = ArrayList<Int>(ampCount)
        for (i in 0 until ampCount) amps.add(data[14 + i].toInt() and 0xFF)
        return LevelPacket(
            sessionId = E1Codec.i32(data, 1),
            offset = E1Codec.i32(data, 5),
            size = data[9].toInt() and 0xFF,
            db = data[10].toInt() and 0xFF,
            dbMax = data[11].toInt() and 0xFF,
            degrees = ((data[12].toInt() and 0xFF) or ((data[13].toInt() and 0xFF) shl 8)).toShort().toInt(),
            amps = amps
        )
    }
}
