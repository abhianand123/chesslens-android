package com.chesslens.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.chesslens.app.R

class SoundManager(context: Context) {
    private val soundPool: SoundPool
    private val moveId: Int
    private val captureId: Int
    private val checkId: Int
    private val notifyId: Int
    private val victoryId: Int

    @Volatile
    var isMuted: Boolean = false

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        moveId = soundPool.load(context, R.raw.move, 1)
        captureId = soundPool.load(context, R.raw.capture, 1)
        checkId = soundPool.load(context, R.raw.check, 1)
        notifyId = soundPool.load(context, R.raw.generic_notify, 1)
        victoryId = soundPool.load(context, R.raw.victory, 1)
    }

    fun playMove(
        isCapture: Boolean = false,
        isCheck: Boolean = false,
        isCheckmate: Boolean = false,
        isGameEnd: Boolean = false
    ) {
        if (isMuted) return
        val id = when {
            isCheckmate || isGameEnd -> victoryId
            isCheck -> checkId
            isCapture -> captureId
            else -> moveId
        }
        soundPool.play(id, 0.9f, 0.9f, 1, 0, 1.0f)
    }

    fun playNotify() {
        if (isMuted) return
        soundPool.play(notifyId, 0.8f, 0.8f, 1, 0, 1.0f)
    }

    fun release() {
        soundPool.release()
    }
}
