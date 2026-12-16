package com.example.karaokestudio.domain.melody

import com.example.karaokestudio.audio.DemoMelody

object MelodySources {

    private const val DEMO_PREFIX = "demo:"

    fun resolve(audioSource: String, storedMelody: String?): ReferenceMelody? {
        if (audioSource.startsWith(DEMO_PREFIX)) return DemoMelody.forSlug(audioSource.removePrefix(DEMO_PREFIX))
        return MelodyCodec.decode(storedMelody)
    }
}
