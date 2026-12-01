package com.dsh.e1pen.protocol

/** E1 设备 -> App 的事件（对应 APK 中 S1E1ActionParser 的 13 个事件）。 */
sealed interface E1Event {

    data class HandshakeCnf(
        val status: Int,
        val protoVersion: Int,
        val timezone: Int
    ) : E1Event

    data class SsnCnf(
        val sn: String,
        val versionFlag: Char,
        val version: Int,
        val bound: Boolean
    ) : E1Event

    data class StateCnf(
        val state: Int,
        val uDisk: Boolean,
        val privacy: Boolean,
        val keyState: Int
    ) : E1Event

    data class RecordStartInd(
        val sessionId: Int,
        val scene: Int,
        val start: Long,
        val status: Int
    ) : E1Event

    data class RecordPauseCnf(
        val sessionId: Int,
        val scene: Int,
        val start: Long,
        val status: Int
    ) : E1Event

    data class RecordResumeCnf(
        val sessionId: Int,
        val scene: Int,
        val start: Long,
        val status: Int
    ) : E1Event

    data class RecordStopInd(
        val sessionId: Int,
        val reason: Int,
        val fileExist: Boolean,
        val fileSize: Int
    ) : E1Event

    data class RecordStartCnf(
        val sessionId: Int,
        val scene: Int,
        val start: Long,
        val status: Int
    ) : E1Event

    data class SettingsCnf(val values: List<Int>) : E1Event

    data class SyncDbInd(val value: Int, val flag: Int) : E1Event

    data class MarkAddInd(val flag: Int) : E1Event

    data class MarkAddCnf(val flag: Int) : E1Event

    data object CancelConnection : E1Event

    data class Unknown(val cmd: Int, val payload: ByteArray) : E1Event
}

/** 录音中的电平/波形包（type=5）。 */
data class LevelPacket(
    val sessionId: Int,
    val offset: Int,
    val size: Int,
    val db: Int,
    val dbMax: Int,
    val degrees: Int,
    val amps: List<Int>
)
