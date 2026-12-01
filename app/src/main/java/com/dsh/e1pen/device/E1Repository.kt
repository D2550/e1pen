package com.dsh.e1pen.device

import android.content.Context
import android.os.Build
import android.util.Log
import com.dsh.e1pen.ble.BleCentral
import com.dsh.e1pen.ble.ConnState
import com.dsh.e1pen.ble.ScanItem
import com.dsh.e1pen.protocol.E1Commands
import com.dsh.e1pen.protocol.E1Event
import com.dsh.e1pen.protocol.E1Parser
import com.dsh.e1pen.protocol.LevelPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * E1 设备仓库：BLE + 协议 + 状态机。
 * 握手流程（来自 StickManager）：
 *   stage0 -> 收 SSN -> bound=false 时等笔上确认 -> stage1 -> 收 SSN(bound=true)
 */
class E1Repository(context: Context) {

    private val tag = "E1Repo"
    private val appContext = context.applicationContext
    val ble = BleCentral(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = appContext.getSharedPreferences("e1pen", Context.MODE_PRIVATE)

    private val _device = MutableStateFlow(DeviceState())
    val device: StateFlow<DeviceState> = _device.asStateFlow()

    private val _recording = MutableStateFlow(RecordingState())
    val recording: StateFlow<RecordingState> = _recording.asStateFlow()

    private val _level = MutableStateFlow<LevelPacket?>(null)
    val level: StateFlow<LevelPacket?> = _level.asStateFlow()

    private val _settings = MutableStateFlow<List<Int>>(emptyList())
    val settings: StateFlow<List<Int>> = _settings.asStateFlow()

    /** UI 消息（toast / 日志） */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var handshakeJob: Job? = null
    private var handshakeGeneration = 0
    @Volatile private var lastStage1At = 0L

    val accountId: String
        get() = prefs.getString(KEY_ACCOUNT, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_ACCOUNT, it).apply()
        }

    var phoneName: String
        get() = prefs.getString(KEY_PHONE_NAME, null) ?: Build.MODEL.orEmpty()
        set(value) {
            prefs.edit().putString(KEY_PHONE_NAME, value).apply()
        }

    init {
        scope.launch {
            ble.frames.collect { onFrame(it) }
        }
        scope.launch {
            ble.battery.collect { b ->
                _device.update { it.copy(battery = b) }
            }
        }
        scope.launch {
            var wasReady = false
            ble.conn.collect { c ->
                when (c) {
                    is ConnState.Ready -> {
                        if (!wasReady) {
                            wasReady = true
                            _device.update { it.copy(handshake = HandshakeState.Idle) }
                            startHandshake()
                        }
                    }
                    is ConnState.Disconnected, is ConnState.Failed -> {
                        wasReady = false
                        handshakeGeneration++
                        handshakeJob?.cancel()
                        _device.update { it.copy(handshake = HandshakeState.Idle) }
                    }
                    else -> Unit
                }
            }
        }
    }

    // ---------------- BLE 操作 ----------------

    fun startScan() = ble.startScan()
    fun stopScan() = ble.stopScan()

    fun connect(item: ScanItem) {
        _device.update { it.copy(name = item.name, address = item.address) }
        ble.connect(item)
    }

    fun disconnect() {
        handshakeGeneration++
        handshakeJob?.cancel()
        ble.disconnect()
    }

    // ---------------- 握手 ----------------

    private fun startHandshake() {
        val gen = ++handshakeGeneration
        handshakeJob?.cancel()
        handshakeJob = scope.launch {
            // 等 MTU 协商（握手帧 102B，MTU 23 时依赖长写，部分固件会失败）
            withTimeoutOrNull(2_000) { ble.mtu.first { it >= 100 } }
            if (gen != handshakeGeneration) return@launch
            val name = phoneName.ifBlank { "Android" }
            sendHandshake(0, name)
            var waited = 0
            while (gen == handshakeGeneration && waited < 30_000) {
                delay(500)
                waited += 500
                val hs = _device.value.handshake
                if (hs is HandshakeState.Bound || hs is HandshakeState.Failed) return@launch
            }
            if (gen == handshakeGeneration && _device.value.handshake is HandshakeState.InProgress) {
                failHandshake("握手超时（请靠近设备/重新连接）")
            }
        }
    }

    private suspend fun sendHandshake(stage: Int, name: String) {
        _device.update { it.copy(handshake = HandshakeState.InProgress) }
        val frame = E1Commands.handshake(stage, name, accountId)
        Log.i(tag, "handshake stage=$stage ${frame.size}B")
        if (!ble.write(frame)) {
            failHandshake("发送握手失败")
        }
    }

    /** 用户在笔上确认后调用（UI 按钮），也可由自动重试触发。 */
    fun confirmOnDevice() {
        val name = phoneName.ifBlank { "Android" }
        handshakeJob?.cancel()
        val gen = handshakeGeneration
        lastStage1At = System.currentTimeMillis()
        handshakeJob = scope.launch {
            if (gen != handshakeGeneration) return@launch
            sendHandshake(1, name)
        }
    }

    private fun failHandshake(reason: String) {
        _device.update { it.copy(handshake = HandshakeState.Failed(reason)) }
        _messages.tryEmit(reason)
    }

    // ---------------- 上行解析 ----------------

    private fun onFrame(frame: ByteArray) {
        probeLargePacket(frame)
        E1Parser.parseLevel(frame)?.let {
            _level.value = it
            return
        }
        when (val ev = E1Parser.parse(frame)) {
            is E1Event.HandshakeCnf -> _device.update {
                it.copy(protoVersion = ev.protoVersion, timezone = ev.timezone)
            }

            is E1Event.SsnCnf -> {
                _device.update {
                    it.copy(
                        sn = ev.sn,
                        versionFlag = ev.versionFlag,
                        firmware = ev.version,
                        bound = ev.bound
                    )
                }
                if (ev.bound) {
                    _device.update { it.copy(handshake = HandshakeState.Bound) }
                    _messages.tryEmit("已连接：${ev.sn}")
                } else {
                    _device.update { it.copy(handshake = HandshakeState.WaitConfirm) }
                    _messages.tryEmit("请在录音笔上确认连接")
                    // 自动补发一次 stage1（用户也可能手动点确认）；2 秒内不重复发送
                    scope.launch {
                        delay(1200)
                        val now = System.currentTimeMillis()
                        if (_device.value.handshake is HandshakeState.WaitConfirm &&
                            now - lastStage1At > 2000
                        ) {
                            lastStage1At = now
                            sendHandshake(1, phoneName.ifBlank { "Android" })
                        }
                    }
                }
            }

            is E1Event.StateCnf -> _device.update {
                it.copy(
                    state = ev.state,
                    uDisk = ev.uDisk,
                    privacy = ev.privacy,
                    keyState = ev.keyState
                )
            }

            is E1Event.RecordStartInd -> _recording.update {
                it.copy(
                    sessionId = ev.sessionId,
                    scene = ev.scene,
                    start = ev.start,
                    status = ev.status,
                    isRecording = true,
                    paused = false
                )
            }

            is E1Event.RecordStartCnf -> _recording.update {
                it.copy(
                    sessionId = ev.sessionId,
                    scene = ev.scene,
                    start = ev.start,
                    status = ev.status,
                    isRecording = true,
                    paused = false
                )
            }

            is E1Event.RecordPauseCnf -> _recording.update {
                it.copy(
                    sessionId = ev.sessionId,
                    scene = ev.scene,
                    start = ev.start,
                    status = ev.status,
                    paused = true
                )
            }

            is E1Event.RecordResumeCnf -> _recording.update {
                it.copy(
                    sessionId = ev.sessionId,
                    scene = ev.scene,
                    start = ev.start,
                    status = ev.status,
                    paused = false
                )
            }

            is E1Event.RecordStopInd -> {
                _recording.update {
                    it.copy(
                        isRecording = false,
                        paused = false,
                        lastStopReason = ev.reason,
                        lastStopFileSize = ev.fileSize,
                        sessionId = ev.sessionId
                    )
                }
                _level.value = null
                _messages.tryEmit("录音结束：session=${ev.sessionId}, 文件大小=${ev.fileSize}")
            }

            is E1Event.SettingsCnf -> _settings.value = ev.values

            is E1Event.SyncDbInd -> _messages.tryEmit("会话库同步：${ev.value}/${ev.flag}")

            is E1Event.MarkAddInd -> _messages.tryEmit("已添加标记 ${ev.flag}")

            is E1Event.MarkAddCnf -> _messages.tryEmit("标记确认 ${ev.flag}")

            is E1Event.CancelConnection -> {
                _messages.tryEmit("设备已断开连接")
                ble.disconnect()
            }

            is E1Event.Unknown -> Log.d(tag, "unknown event cmd=${ev.cmd} ${ev.payload.size}B")

            null -> Unit
        }
    }

    // ---------------- 命令 ----------------

    suspend fun refreshState() = ble.write(E1Commands.getState())

    suspend fun startRecord(recordType: Int) = ble.write(E1Commands.recordStart(recordType))

    suspend fun pauseRecord(): Boolean {
        val sid = _recording.value.sessionId
        if (sid == 0) return false
        return ble.write(E1Commands.recordPause(sid))
    }

    suspend fun resumeRecord(recordType: Int): Boolean {
        val sid = _recording.value.sessionId
        if (sid == 0) return false
        return ble.write(E1Commands.recordResume(sid, recordType))
    }

    suspend fun stopRecord() = ble.write(E1Commands.recordStop())

    suspend fun addMark() = ble.write(E1Commands.mark())

    suspend fun syncDb(start: Int = 0) = ble.write(E1Commands.syncDb(start))

    suspend fun applySettings(mode: Int, noise: Int, format: Int) =
        ble.write(E1Commands.settings(mode, noise, format))

    suspend fun depair() = ble.write(E1Commands.depair(true))

    fun setPhoneName(name: String) {
        phoneName = name
    }

    fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    /**
     * 调试：type=5 的电平包头固定 24 字节。若你的固件在 24 字节后还带音频，
     * 这里会把整包存到 filesDir/probe/，用于确认 E1 是否真的流式传音频。
     */
    private fun probeLargePacket(frame: ByteArray) {
        if (frame.size <= 24) return
        if ((frame[0].toInt() and 0xFF) != 0x05) return
        runCatching {
            val dir = java.io.File(appContext.filesDir, "probe")
            if (!dir.isDirectory && !dir.mkdirs()) return
            if ((dir.listFiles()?.size ?: 0) > 200) return
            java.io.File(dir, "pkt_${System.currentTimeMillis()}_${frame.size}.bin")
                .writeBytes(frame)
        }
    }

    private companion object {
        const val KEY_ACCOUNT = "account_id"
        const val KEY_PHONE_NAME = "phone_name"
    }
}
