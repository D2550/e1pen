package com.dsh.e1pen.protocol

import java.security.MessageDigest

/** App -> E1 命令构造（命令号与载荷来自 S1E1ActionCreator）。 */
object E1Commands {

    fun handshake(stage: Int, deviceName: String, accountId: String): ByteArray {
        val nameBytes = deviceName.toByteArray(Charsets.UTF_8)
        val uid = accountBytes(accountId)
        val body = ByteArray(3 + 80 + uid.size)
        body[0] = 2 // 协议主版本
        body[1] = 3 // 协议次版本
        body[2] = stage.toByte()
        val n = minOf(nameBytes.size, 80)
        nameBytes.copyInto(body, 3, 0, n)
        uid.copyInto(body, 3 + 80)
        return E1Codec.rawFrame(1, body)
    }

    /** 账号标识：MD5(unionId) 的前 16 个十六进制字符（ASCII 16 字节）。 */
    fun accountBytes(accountId: String): ByteArray {
        val digest = MessageDigest.getInstance("MD5").digest(accountId.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        return hex.substring(0, 16).toByteArray(Charsets.US_ASCII)
    }

    fun getState(): ByteArray = E1Codec.frame(3)

    fun depair(clear: Boolean = true): ByteArray =
        E1Codec.frame(5, E1Codec.Param(if (clear) 1 else 0, 1))

    fun recordStart(recordType: Int): ByteArray =
        E1Codec.frame(
            20,
            E1Codec.Param(1, 1),
            E1Codec.Param(recordType, 1),
            E1Codec.Param(0, 4)
        )

    fun recordPause(sessionId: Int): ByteArray =
        E1Codec.frame(21, E1Codec.Param(sessionId, 4))

    fun recordResume(sessionId: Int, recordType: Int): ByteArray =
        E1Codec.frame(22, E1Codec.Param(sessionId, 4), E1Codec.Param(recordType, 1))

    fun recordStop(): ByteArray = E1Codec.frame(23)

    /** 设置：01 20 00 02 <mode> <noise> <format> */
    fun settings(mode: Int, noise: Int, format: Int): ByteArray =
        E1Codec.frame(
            32,
            E1Codec.Param(2, 1),
            E1Codec.Param(mode, 1),
            E1Codec.Param(noise, 1),
            E1Codec.Param(format, 1)
        )

    /** 单字节设置（APK 中 s1Setting(true, x)：01 20 00 <x>）。 */
    fun settingsSingle(value: Int): ByteArray =
        E1Codec.frame(32, E1Codec.Param(value, 1))

    fun syncDb(start: Int): ByteArray = E1Codec.frame(33, E1Codec.Param(start, 4))

    fun mark(): ByteArray = E1Codec.frame(34)
}

enum class E1RecordType(val value: Int, val label: String) {
    COMMON(1, "普通录音"),
    NEWS(2, "采访"),
    SPEECH(3, "演讲"),
    MEMO(4, "备忘"),
    MUSIC(5, "音乐"),
    MEETING(6, "会议"),
    PHONE(7, "手机录音"),
    TRAINING(8, "听课")
}

enum class E1Mode(val value: Int, val label: String) {
    MEETING(1, "会议"),
    INTERVIEW(2, "采访"),
    LECTURE(3, "听课"),
    MUSIC(4, "音乐")
}

enum class E1Noise(val value: Int, val label: String) {
    REAL(0, "真实音质"),
    AUGMENTED(1, "人声增强"),
    PURE(2, "纯净人声")
}

enum class E1Format(val value: Int, val label: String) {
    MP3_192(2, "MP3 192k"),
    MP3_256(3, "MP3 256k"),
    PCM_48K_16(5, "PCM 48k/16bit"),
    PCM_48K_24(10, "PCM 48k/24bit"),
    PCM_96K_24(7, "PCM 96k/24bit")
}
