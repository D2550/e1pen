package com.dsh.e1pen.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dsh.e1pen.MainViewModel
import com.dsh.e1pen.ai.Langs

@Composable
fun LiveScreen(vm: MainViewModel) {
    val running by vm.liveRunning.collectAsStateWithLifecycle()
    val lines by vm.liveLines.collectAsStateWithLifecycle()
    val partial by vm.livePartial.collectAsStateWithLifecycle()
    val error by vm.liveError.collectAsStateWithLifecycle()

    var src by remember { mutableStateOf("zh") }
    var dst by remember { mutableStateOf("en") }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SelectRow("识别语言", Langs.all, Langs.all.first { it.code == src }, { it.label }) {
            src = it.code
        }
        SelectRow("译为", Langs.all, Langs.all.first { it.code == dst }, { it.label }) {
            dst = it.code
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.startLive(src, dst) },
                enabled = !running,
                modifier = Modifier.weight(1f)
            ) { Text("开始") }
            OutlinedButton(
                onClick = { vm.stopLive() },
                enabled = running,
                modifier = Modifier.weight(1f)
            ) { Text("停止") }
            OutlinedButton(
                onClick = { vm.clearLive() },
                modifier = Modifier.weight(1f)
            ) { Text("清空") }
        }
        Text(
            "音频源：手机麦克风。E1 的 BLE 协议只传电平/波形，不传音频；“同传”= 实时识别 + 离线翻译。",
            style = MaterialTheme.typography.bodySmall
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(lines, key = { it.id }) { line ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(line.text, style = MaterialTheme.typography.bodyLarge)
                        line.translation?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (line.translating) {
                            Text("翻译中…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (partial.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    partial,
                    Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
