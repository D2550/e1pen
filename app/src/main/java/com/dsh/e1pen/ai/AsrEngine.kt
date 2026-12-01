package com.dsh.e1pen.ai

import android.content.Context
import java.io.File

data class AsrUpdate(val text: String, val isFinal: Boolean)

interface AsrEngine : AutoCloseable {
    /** 送入 16k 单声道 PCM；返回增量/整句结果。 */
    fun accept(pcm: ShortArray, len: Int = pcm.size): AsrUpdate

    /** 收尾，返回剩余文本。 */
    fun finish(): String

    fun reset()
}

/** 查找 Vosk 模型目录（需用户把模型放到 filesDir/vosk-cn）。 */
object VoskModels {
    fun find(context: Context, lang: String = "cn"): File? {
        val candidates = listOf(
            File(context.filesDir, "vosk-$lang"),
            File(context.getExternalFilesDir(null), "vosk-$lang"),
            File(context.filesDir, "vosk")
        )
        return candidates.firstOrNull { it.isDirectory && File(it, "conf").isDirectory }
    }

    fun installHint(context: Context): String {
        val dir = File(context.filesDir, "vosk-cn").absolutePath
        return "未找到离线识别模型。请把 Vosk 中文模型解压到：\n$dir\n" +
            "（adb push vosk-model-small-cn-0.22/. $dir）"
    }
}
