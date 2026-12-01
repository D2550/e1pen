package com.dsh.e1pen.ai

import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

/** 基于 Vosk 的流式离线识别。 */
class VoskAsr(modelDir: File, sampleRate: Float = 16000f) : AsrEngine {

    private val model = Model(modelDir.absolutePath)
    private val recognizer = Recognizer(model, sampleRate)

    override fun accept(pcm: ShortArray, len: Int): AsrUpdate {
        if (len <= 0) return AsrUpdate("", false)
        val isFinal = recognizer.acceptWaveForm(pcm, len)
        val json = if (isFinal) recognizer.getResult() else recognizer.getPartialResult()
        val text = JSONObject(json).optString(if (isFinal) "text" else "partial")
        return AsrUpdate(text, isFinal)
    }

    override fun finish(): String {
        val json = recognizer.getFinalResult()
        return JSONObject(json).optString("text")
    }

    override fun reset() {
        recognizer.reset()
    }

    override fun close() {
        runCatching { recognizer.close() }
        runCatching { model.close() }
    }
}
