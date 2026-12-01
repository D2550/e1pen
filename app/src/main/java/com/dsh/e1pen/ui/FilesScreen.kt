package com.dsh.e1pen.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
fun FilesScreen(vm: MainViewModel) {
    val busy by vm.fileBusy.collectAsStateWithLifecycle()
    val status by vm.fileStatus.collectAsStateWithLifecycle()
    val text by vm.fileText.collectAsStateWithLifecycle()
    val translated by vm.fileTranslated.collectAsStateWithLifecycle()

    var dst by remember { mutableStateOf("en") }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.transcribeFile(uri)
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("选择 .WAV 文件（U盘 / 本机）") }
        Text(
            "用法：录音笔用数据线连手机，在系统文件选择器里进入录音笔的 U 盘，选 <日期>/<时间>.WAV。" +
                ".AVC 是压缩格式，本程序暂不解析。",
            style = MaterialTheme.typography.bodySmall
        )
        if (status.isNotBlank()) {
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }
        SelectRow("译为", Langs.all, Langs.all.first { it.code == dst }, { it.label }) {
            dst = it.code
        }
        OutlinedButton(
            onClick = { vm.translateFile(dst) },
            enabled = text.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("翻译识别结果") }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (text.isNotBlank()) {
                Text("识别结果", style = MaterialTheme.typography.titleSmall)
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
            }
            if (translated.isNotBlank()) {
                Text("翻译", style = MaterialTheme.typography.titleSmall)
                SelectionContainer {
                    Text(translated, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
