package com.dsh.e1pen

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dsh.e1pen.ai.AsrEngine
import com.dsh.e1pen.ai.Langs
import com.dsh.e1pen.ai.MlKitTranslator
import com.dsh.e1pen.ai.VoskAsr
import com.dsh.e1pen.ai.VoskModels
import com.dsh.e1pen.ble.ScanItem
import com.dsh.e1pen.device.E1Repository
import com.dsh.e1pen.live.FileTranscriber
import com.dsh.e1pen.live.LiveSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo: E1Repository = (app as E1App).repo
    private val translator = MlKitTranslator()

    // BLE / 设备状态
    val scans = repo.ble.scans
    val conn = repo.ble.conn
    val battery = repo.ble.battery
    val device = repo.device
    val recording = repo.recording
    val level = repo.level
    val settings = repo.settings
    val messages = repo.messages

    private val _phoneName = MutableStateFlow(repo.phoneName)
    val phoneName: StateFlow<String> = _phoneName.asStateFlow()

    // 实时转写 / 同传
    private val live = LiveSession(
        asrFactory = { createAsr() },
        translator = translator,
        scope = viewModelScope
    )
    val liveLines = live.lines
    val livePartial = live.partial
    val liveRunning = live.running
    val liveError = live.error

    // 文件转写
    private val _fileText = MutableStateFlow("")
    val fileText: StateFlow<String> = _fileText.asStateFlow()
    private val _fileStatus = MutableStateFlow("")
    val fileStatus: StateFlow<String> = _fileStatus.asStateFlow()
    private val _fileBusy = MutableStateFlow(false)
    val fileBusy: StateFlow<Boolean> = _fileBusy.asStateFlow()
    private val _fileTranslated = MutableStateFlow("")
    val fileTranslated: StateFlow<String> = _fileTranslated.asStateFlow()

    // ---------------- BLE ----------------

    fun startScan() = repo.startScan()
    fun stopScan() = repo.stopScan()
    fun connect(item: ScanItem) = repo.connect(item)
    fun disconnect() = repo.disconnect()
    fun confirmHandshake() = repo.confirmOnDevice()
    fun refreshState() = launchIo("读取状态失败") { repo.refreshState() }
    fun startRecord(recordType: Int) = launchIo("开始录音失败") { repo.startRecord(recordType) }
    fun pauseRecord() = launchIo("暂停失败") { repo.pauseRecord() }
    fun resumeRecord(recordType: Int) = launchIo("继续失败") { repo.resumeRecord(recordType) }
    fun stopRecord() = launchIo("停止失败") { repo.stopRecord() }
    fun addMark() = launchIo("标记失败") { repo.addMark() }
    fun syncDb() = launchIo("同步失败") { repo.syncDb(0) }
    fun applySettings(mode: Int, noise: Int, format: Int) =
        launchIo("设置失败") { repo.applySettings(mode, noise, format) }
    fun depair() = launchIo("解绑失败") { repo.depair() }

    fun setPhoneName(name: String) {
        _phoneName.value = name
        repo.setPhoneName(name)
    }

    // ---------------- 实时转写 ----------------

    fun startLive(src: String, dst: String) = live.start(src, dst)
    fun stopLive() = live.stop()
    fun clearLive() = live.clear()

    fun langLabel(code: String) = Langs.label(code)

    // ---------------- 文件转写 ----------------

    fun transcribeFile(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _fileBusy.value = true
            _fileStatus.value = "读取文件…"
            _fileText.value = ""
            _fileTranslated.value = ""
            try {
                // 直接流式读取（SAF 的 U 盘文件不走缓存拷贝，支持大文件）
                val input = app.contentResolver.openInputStream(uri)
                    ?: error("无法打开文件")
                input.use { ins ->
                    _fileStatus.value = "识别中…"
                    val text = FileTranscriber.transcribe(
                        input = ins,
                        asrFactory = { createAsr() },
                        onSeconds = { sec -> _fileStatus.value = "识别中… %.0f 秒".format(sec) }
                    )
                    _fileText.value = text
                    _fileStatus.value =
                        if (text.isBlank()) "没有识别到文字" else "完成，共 ${text.length} 字"
                }
            } catch (t: Throwable) {
                _fileStatus.value = t.message ?: "转写失败"
            } finally {
                _fileBusy.value = false
            }
        }
    }

    fun translateFile(target: String) {
        val text = _fileText.value
        if (text.isBlank()) return
        viewModelScope.launch {
            _fileTranslated.value = "翻译中…"
            _fileTranslated.value = runCatching {
                translator.translate(text.take(4000), "zh", target)
            }.getOrElse { "翻译失败：${it.message}" }
        }
    }

    private fun createAsr(): AsrEngine {
        val ctx = getApplication<Application>()
        val dir = VoskModels.find(ctx) ?: error(VoskModels.installHint(ctx))
        return VoskAsr(dir)
    }

    private fun launchIo(failMessage: String, block: suspend () -> Any?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { block() }.onFailure { t ->
                repo.emitMessage("$failMessage：${t.message}")
            }
        }
    }
}
