package com.dsh.e1pen.device

import com.dsh.e1pen.protocol.LevelPacket

sealed interface HandshakeState {
    data object Idle : HandshakeState
    data object InProgress : HandshakeState
    data object WaitConfirm : HandshakeState
    data object Bound : HandshakeState
    data class Failed(val reason: String) : HandshakeState
}

data class DeviceState(
    val name: String? = null,
    val address: String? = null,
    val sn: String = "",
    val versionFlag: Char = ' ',
    val firmware: Int = 0,
    val bound: Boolean = false,
    val protoVersion: Int = 0,
    val timezone: Int = 0,
    val battery: Int? = null,
    val state: Int = 0,
    val uDisk: Boolean = false,
    val privacy: Boolean = false,
    val keyState: Int = 0,
    val handshake: HandshakeState = HandshakeState.Idle
)

data class RecordingState(
    val sessionId: Int = 0,
    val scene: Int = 0,
    val start: Long = 0,
    val status: Int = 0,
    val isRecording: Boolean = false,
    val paused: Boolean = false,
    val lastStopFileSize: Int = 0,
    val lastStopReason: Int = -1
)

data class E1Snapshot(
    val device: DeviceState = DeviceState(),
    val recording: RecordingState = RecordingState(),
    val level: LevelPacket? = null,
    val settings: List<Int> = emptyList()
)
