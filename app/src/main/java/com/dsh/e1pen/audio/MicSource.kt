package com.dsh.e1pen.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/** 手机麦克风 16k 单声道 PCM（离线 ASR/同传的音频源）。 */
@SuppressLint("MissingPermission")
object MicSource {

    fun stream(sampleRate: Int = 16000, frameSamples: Int = 1600): Flow<ShortArray> = flow {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return@flow
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf * 2, frameSamples * 2 * 4)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@flow
        }
        try {
            record.startRecording()
            val buf = ShortArray(frameSamples)
            while (currentCoroutineContext().isActive) {
                val n = record.read(buf, 0, buf.size)
                if (n > 0) emit(buf.copyOf(n))
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }.flowOn(Dispatchers.IO)
}
