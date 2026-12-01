package com.dsh.e1pen.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dsh.e1pen.MainViewModel
import com.dsh.e1pen.ble.ConnState

@Composable
fun ScanScreen(vm: MainViewModel) {
    val scans by vm.scans.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            "1. 打开录音笔（E1/S1），靠近手机\n2. 点击扫描，选择带 1910 服务的设备",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(8.dp))
        Row {
            Button(onClick = { vm.startScan() }) { Text("扫描设备") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { vm.stopScan() }) { Text("停止") }
        }
        if (conn is ConnState.Failed) {
            Text(
                "连接失败：${(conn as ConnState.Failed).message}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(scans, key = { it.address }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${item.address} · RSSI ${item.rssi}" +
                                    if (item.hasE1Service) " · 1910" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = { vm.connect(item) },
                            enabled = conn !is ConnState.Connecting
                        ) { Text("连接") }
                    }
                }
            }
        }
        Text(
            "提示：E1 广播里必须带 00001910 服务；若列表为空，先确认蓝牙已开、已配对/未配对均可。",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
