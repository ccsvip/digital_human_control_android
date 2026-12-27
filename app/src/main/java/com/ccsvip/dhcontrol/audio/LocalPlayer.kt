package com.ccsvip.dhcontrol.audio

import android.media.MediaPlayer
import java.io.File

/** 本地播放 TTS / 问答返回的音频，不把音频再发给设备。 */
class LocalPlayer(private val cacheDir: File) {
    private var player: MediaPlayer? = null
    private var file: File? = null

    fun play(bytes: ByteArray, contentType: String, onDone: () -> Unit, onError: (String) -> Unit) {
        stop()
        val ext = when {
            contentType.contains("mpeg") || contentType.contains("mp3") -> "mp3"
            contentType.contains("ogg") -> "ogg"
            contentType.contains("aac") || contentType.contains("mp4") -> "m4a"
            else -> "wav"
        }
        val target = File(cacheDir, "dh-audio-${System.currentTimeMillis()}.$ext")
        target.writeBytes(bytes)
        file = target
        val media = MediaPlayer()
        player = media
        try {
            media.setDataSource(target.absolutePath)
            media.setOnCompletionListener {
                onDone()
                release(media, target)
            }
            media.setOnErrorListener { _, _, _ ->
                onError("音频播放失败")
                release(media, target)
                true
            }
            media.setOnPreparedListener { player ->
                if (this.player !== player) return@setOnPreparedListener
                try {
                    player.start()
                } catch (error: Exception) {
                    release(player, target)
                    onError(error.message ?: "音频播放失败")
                }
            }
            media.prepareAsync()
        } catch (error: Exception) {
            release(media, target)
            onError(error.message ?: "音频播放失败")
        }
    }

    fun stop() {
        val current = player
        val currentFile = file
        player = null
        file = null
        if (current != null) {
            runCatching { current.stop() }
            runCatching { current.release() }
        }
        currentFile?.delete()
    }

    private fun release(media: MediaPlayer, target: File) {
        if (player === media) player = null
        runCatching { media.release() }
        if (file === target) file = null
        target.delete()
    }
}
