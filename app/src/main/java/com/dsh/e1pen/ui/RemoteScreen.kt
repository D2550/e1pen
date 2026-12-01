package com.dsh.e1pen.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dsh.e1pen.MainViewModel
import com.dsh.e1pen.device.DeviceState
import com.dsh.e1pen.device.HandshakeState
import com.dsh.e1pen.device.RecordingState
import com.dsh.e1pen.protocol.E1Format
import com.dsh.e1pen.protocol.E1Mode
import com.dsh.e1pen.protocol.E1Noise
import com.dsh.e1pen.protocol.E1RecordType
import com.dsh.e1pen.protocol.LevelPacket

@Composable
fun RemoteScreen(vm: MainViewModel) {
    val device by vm.device.collectAsStateWithLifecycle()
    val recording by vm.recording.collectAsStateWithLifecycle()
    val level by vm.level.collectAsStateWithLifecycle()
    val phoneName by vm.phoneName.collectAsStateWithLifecycle()

    var recordType by remember { mutableStateOf(E1RecordType.COMMON) }
    var mode by remember { mutableStateOf(E1Mode.MEETING) }
    var noise by remember { mutableStateOf(E1Noise.REAL) }
    var format by remember { mutableStateOf(E1Format.PCM_48K_16) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { DeviceCard(device) }
        item { HandshakeCard(device, phoneName, vm) }
        item { RecordCard(recording, recordType, onType = { recordType = it }, vm = vm) }
        item { LevelCard(level) }
        item {
            SettingsCard(
                mode = mode,
                noise = noise,
                format = format,
                onMode = { mode = it },
                onNoise = { noise = it },
                onFormat = { format = it },
                onApply = { vm.applySettings(mode.value, noise.value, format.value) }
            )
        }
        item { ActionsCard(vm) }
    }
}

@Composable
private fun DeviceCard(device: DeviceState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("设备信息", style = MaterialTheme.typography.titleMedium)
            InfoRow("名称", device.name ?: "-")
            InfoRow("SN", device.sn.ifBlank { "-" })
            InfoRow(
                "固件",
                if (device.firmware > 0) "${device.versionFlag}${device.firmware}" else "-"
            )
            InfoRow("电量", device.battery?.let { "$it%" } ?: "-")
            InfoRow("状态码", device.state.toString())
            InfoRow("U盘模式", if (device.uDisk) "是（无法录音）" else "否")
            InfoRow("隐私模式", if (device.privacy) "开" else "关")
            InfoRow("按键状态", device.keyState.toString())
        }
    }
}

@Composable
private fun HandshakeCard(device: DeviceState, phoneName: String, vm: MainViewModel) {
    var name by remember(phoneName) { mutableStateOf(phoneName) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("连接握手", style = MaterialTheme.typography.titleMedium)
            when (val hs = device.handshake) {
                is HandshakeState.Bound -> Text("已绑定，可以遥控录音")
                is HandshakeState.InProgress -> Text("握手中…（stage 0，等待设备返回 SN）")
                is HandshakeState.WaitConfirm -> {
                    Text("请在录音笔上确认连接：设置 → 网络和连接 → 蓝牙 → 连手机 APP 遥控录音")
                    Button(onClick = { vm.confirmHandshake() }) { Text("我已在笔上确认") }
                }
                is HandshakeState.Failed -> Text(
                    hs.reason,
                    color = MaterialTheme.colorScheme.error
                )
                HandshakeState.Idle -> Text("等待握手")
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("手机名（握手时写入 80 字节）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { vm.setPhoneName(name.ifBlank { "Android" }) }) {
                Text("保存手机名")
            }
        }
    }
}

@Composable
private fun RecordCard(
    recording: RecordingState,
    recordType: E1RecordType,
    onType: (E1RecordType) -> Unit,
    vm: MainViewModel
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("录音控制", style = MaterialTheme.typography.titleMedium)
            InfoRow(
                "当前",
                if (recording.isRecording) {
                    "录音中 · session=${recording.sessionId}" + if (recording.paused) "（已暂停）" else ""
                } else {
                    "未录音"
                }
            )
            InfoRow("起始", recording.start.toString())
            SelectRow(
                "录音类型",
                E1RecordType.entries.toList(),
                recordType,
                { it.label },
                onType
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.startRecord(recordType.value) },
                    enabled = !recording.isRecording,
                    modifier = Modifier.weight(1f)
                ) { Text("开始") }
                Button(
                    onClick = { vm.pauseRecord() },
                    enabled = recording.isRecording && !recording.paused,
                    modifier = Modifier.weight(1f)
                ) { Text("暂停") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.resumeRecord(recordType.value) },
                    enabled = recording.isRecording && recording.paused,
                    modifier = Modifier.weight(1f)
                ) { Text("继续") }
                OutlinedButton(
                    onClick = { vm.stopRecord() },
                    enabled = recording.isRecording,
                    modifier = Modifier.weight(1f)
                ) { Text("停止") }
            }
            if (recording.lastStopReason >= 0) {
                Text(
                    "上次结束：reason=${recording.lastStopReason}, size=${recording.lastStopFileSize}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun LevelCard(level: LevelPacket?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("录音电平（设备上报）", style = MaterialTheme.typography.titleMedium)
            if (level == null) {
                Text("等待录音中的电平包…", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("dB ${level.db} / max ${level.dbMax} / offset ${level.offset}")
                Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                    val amps = level.amps
                    if (amps.isNotEmpty()) {
                        val bar = size.width / amps.size
                        amps.forEachIndexed { i, a ->
                            val h = size.height * (a.coerceIn(0, 255) / 255f)
                            drawRoundRect(
                                color = Color(0xFF1A73E8),
                                topLeft = Offset(i * bar + bar * 0.15f, size.height - h),
                                size = Size(bar * 0.7f, h),
                                cornerRadius = CornerRadius(3f, 3f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    mode: E1Mode,
    noise: E1Noise,
    format: E1Format,
    onMode: (E1Mode) -> Unit,
    onNoise: (E1Noise) -> Unit,
    onFormat: (E1Format) -> Unit,
    onApply: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("录音设置", style = MaterialTheme.typography.titleMedium)
            SelectRow("模式", E1Mode.entries.toList(), mode, { it.label }, onMode)
            SelectRow("降噪", E1Noise.entries.toList(), noise, { it.label }, onNoise)
            SelectRow("格式", E1Format.entries.toList(), format, { it.label }, onFormat)
            Spacer(Modifier.height(4.dp))
            Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) { Text("下发设置") }
        }
    }
}

@Composable
private fun ActionsCard(vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("其他", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.addMark() }, modifier = Modifier.weight(1f)) {
                    Text("打标记")
                }
                OutlinedButton(onClick = { vm.syncDb() }, modifier = Modifier.weight(1f)) {
                    Text("同步会话库")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.refreshState() }, modifier = Modifier.weight(1f)) {
                    Text("刷新状态")
                }
                OutlinedButton(onClick = { vm.depair() }, modifier = Modifier.weight(1f)) {
                    Text("解绑")
                }
            }
            OutlinedButton(onClick = { vm.disconnect() }, modifier = Modifier.fillMaxWidth()) {
                Text("断开连接")
            }
            Text(
                "说明：E1 不支持通过 BLE 传文件/对时/OTA；文件请用 U盘模式导出 .WAV 后在“文件”页转写。",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
