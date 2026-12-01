package com.dsh.e1pen.live

import com.dsh.e1pen.ai.AsrEngine
import com.dsh.e1pen.ai.Translator
import com.dsh.e1pen.audio.MicSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 边说边转写 / 同传：麦克风 -> Vosk 流式识别 -> ML Kit 翻译。
 *
 * 注意：E1 的 BLE 协议不带音频（只带电平包），所以实时转写的音频源是手机麦克风。
 * 若要转写笔内录音，请用"文件"页导入 .WAV（U盘模式导出）。
 */
class LiveSession(
    private val asrFactory: () -> AsrEngine,
    private val translator: Translator?,
    private val scope: CoroutineScope
) {

    data class Line(
        val id: Long,
        val text: String,
        val translation: String? = null,
        val translating: Boolean = false
    )

    private val _lines = MutableStateFlow<List<Line>>(emptyList())
    val lines: StateFlow<List<Line>> = _lines.asStateFlow()

    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var job: Job? = null
    private var seq = 0L
    private var epoch = 0L
    private var src = "zh"
    private var dst = "en"

    fun start(source: String, target: String) {
        if (_running.value) return
        src = source
        dst = target
        _error.value = null
        _running.value = true
        val myJob = scope.launch(Dispatchers.IO) {
            var engine: AsrEngine? = null
            try {
                val eng = asrFactory()
                engine = eng
                MicSource.stream().collect { pcm ->
                    val update = eng.accept(pcm, pcm.size)
                    if (update.isFinal) {
                        _partial.value = ""
                        if (update.text.isNotBlank()) addLine(update.text)
                    } else {
                        _partial.value = update.text
                    }
                }
            } catch (t: Throwable) {
                if (t !is kotlinx.coroutines.CancellationException) {
                    _error.value = t.message ?: "识别失败"
                }
            } finally {
                val tail = runCatching { engine?.finish() }.getOrNull().orEmpty()
                if (tail.isNotBlank()) addLine(tail)
                runCatching { engine?.close() }
                _partial.value = ""
                // 仅当本会话仍是当前会话时才复位运行状态（防止 stop 后立刻 start 被旧 finally 覆盖）
                if (job === myJob) {
                    _running.value = false
                }
            }
        }
        job = myJob
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun clear() {
        epoch++
        _lines.value = emptyList()
        _partial.value = ""
    }

    private fun addLine(text: String) {
        val id = ++seq
        val e = epoch
        _lines.update { it + Line(id, text, translating = translator != null) }
        val tr = translator ?: return
        scope.launch(Dispatchers.IO) {
            val result = runCatching { tr.translate(text, src, dst) }.getOrNull()
            // 清空/新一轮后，丢弃迟到的翻译结果
            if (e == epoch) {
                _lines.update { list ->
                    list.map {
                        if (it.id == id) it.copy(translation = result ?: "翻译失败", translating = false) else it
                    }
                }
            }
        }
    }
}
