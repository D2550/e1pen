package com.dsh.e1pen.live

import com.dsh.e1pen.ai.AsrEngine
import com.dsh.e1pen.audio.Wav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** 把 WAV（U盘导出的 .WAV / SAF 流）转写成文本。 */
object FileTranscriber {

    suspend fun transcribe(
        file: File,
        asrFactory: () -> AsrEngine,
        onSeconds: (Float) -> Unit = {}
    ): String = transcribe(file.inputStream(), asrFactory, onSeconds)

    suspend fun transcribe(
        input: InputStream,
        asrFactory: () -> AsrEngine,
        onSeconds: (Float) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val asr = asrFactory()
        try {
            val sb = StringBuilder()
            var samples = 0L
            Wav.stream(input).collect { pcm ->
                val update = asr.accept(pcm, pcm.size)
                if (update.isFinal && update.text.isNotBlank()) {
                    sb.append(update.text).append('\n')
                }
                samples += pcm.size
                onSeconds(samples / 16000f)
            }
            val tail = asr.finish()
            if (tail.isNotBlank()) sb.append(tail)
            sb.toString().trim()
        } finally {
            runCatching { asr.close() }
        }
    }
}
