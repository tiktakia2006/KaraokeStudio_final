package com.example.karaokestudio.domain.scoring

enum class MicHealth { LISTENING, OK, SILENT }

class MicHealthMonitor(private val silentFrames: Int = SILENT_FRAMES) {

    private var quiet = 0
    private var heard = false

    fun update(amplitude: Int): MicHealth {
        if (amplitude >= SIGNAL_LEVEL) {
            quiet = 0
            heard = true
        } else {
            quiet++
        }
        return when {
            quiet >= silentFrames -> MicHealth.SILENT
            heard -> MicHealth.OK
            else -> MicHealth.LISTENING
        }
    }

    fun reset() {
        quiet = 0
        heard = false
    }

    companion object {
        const val SIGNAL_LEVEL = 6
        const val SILENT_FRAMES = 25
    }
}
