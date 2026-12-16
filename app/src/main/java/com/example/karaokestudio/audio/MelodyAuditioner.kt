package com.example.karaokestudio.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.karaokestudio.domain.melody.MelodyRenderer
import com.example.karaokestudio.domain.melody.ReferenceMelody

class MelodyAuditioner {

    private var track: AudioTrack? = null

    val isPlaying: Boolean get() = track?.playState == AudioTrack.PLAYSTATE_PLAYING

    fun play(melody: ReferenceMelody, fromMs: Long = 0L, onFinished: () -> Unit = {}) {
        stop()
        val pcm = MelodyRenderer.render(melody, fromMs, limitMs = AUDITION_LIMIT_MS)
        if (pcm.isEmpty()) {
            onFinished()
            return
        }
        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(MelodyRenderer.SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        created.write(pcm, 0, pcm.size)
        created.setNotificationMarkerPosition(pcm.size)
        created.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(source: AudioTrack?) {
                onFinished()
            }

            override fun onPeriodicNotification(source: AudioTrack?) {}
        })
        track = created
        created.play()
    }

    fun stop() {
        val current = track ?: return
        track = null
        try {
            current.stop()
        } catch (e: IllegalStateException) {
            return
        } finally {
            current.release()
        }
    }

    companion object {
        const val AUDITION_LIMIT_MS = 90_000L
    }
}
