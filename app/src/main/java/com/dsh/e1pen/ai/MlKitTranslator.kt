package com.dsh.e1pen.ai

import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import com.google.mlkit.nl.translate.Translator as MlKitClient

/**
 * ML Kit 离线翻译。
 * 首次使用某个语言对时会下载模型（需要一次网络），之后完全离线。
 * 如果要求"安装包内置模型"，可把本类替换成 ONNX Runtime + Opus-MT 实现，接口不变。
 */
class MlKitTranslator : Translator {

    private val clients = HashMap<String, MlKitClient>()

    override suspend fun translate(text: String, from: String, to: String): String {
        if (text.isBlank()) return ""
        val src = mlKit(from)
        val dst = mlKit(to)
        if (src == dst) return text
        val client = clients.getOrPut("$src->$dst") {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(src)
                    .setTargetLanguage(dst)
                    .build()
            )
        }
        client.downloadModelIfNeeded().await()
        return client.translate(text).await()
    }

    private fun mlKit(code: String): String = when (code) {
        "zh" -> TranslateLanguage.CHINESE
        "en" -> TranslateLanguage.ENGLISH
        "ja" -> TranslateLanguage.JAPANESE
        "ko" -> TranslateLanguage.KOREAN
        else -> TranslateLanguage.ENGLISH
    }

    override fun close() {
        clients.values.forEach { runCatching { it.close() } }
        clients.clear()
    }
}
