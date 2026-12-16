package com.example.karaokestudio.audio

import com.example.karaokestudio.domain.lyrics.LrcFormatter
import com.example.karaokestudio.domain.melody.MelodyNote
import com.example.karaokestudio.domain.melody.ReferenceMelody
import kotlin.math.ceil
import kotlin.math.roundToLong

class ClassicPhrase(val lyric: String, val notes: String)

class ClassicSong(
    val slug: String,
    val title: String,
    val artist: String,
    val genre: String,
    val bpm: Int,
    val rootMidi: Int,
    val chords: List<List<Int>>,
    val phrases: List<ClassicPhrase>
)

class TimedLine(val startMs: Long, val text: String)

object ClassicSongs {

    const val INTRO_BEATS = 4.0
    const val OUTRO_BEATS = 4.0
    const val ARTICULATION = 0.92
    const val TAIL_SECONDS = 1

    private val TONIC = listOf(0, 4, 7)
    private val SUBDOMINANT = listOf(5, 9, 12)
    private val DOMINANT = listOf(7, 11, 14)
    private val NOTE = Regex("^([A-G])([#b]?)(-?\\d)$")
    private val LETTER_SEMITONES = intArrayOf(9, 11, 0, 2, 4, 5, 7)

    val all: List<ClassicSong> = listOf(
        ClassicSong(
            slug = "classic-twinkle",
            title = "Twinkle, Twinkle, Little Star",
            artist = "Традиційна (Jane Taylor, 1806)",
            genre = "Дитяча",
            bpm = 100,
            rootMidi = 60,
            chords = listOf(
                TONIC, TONIC, TONIC, SUBDOMINANT, TONIC, TONIC, DOMINANT,
                TONIC, DOMINANT, TONIC, TONIC, SUBDOMINANT, TONIC, TONIC
            ),
            phrases = listOf(
                ClassicPhrase("Twinkle, twinkle, little star,", "C4:1 C4:1 G4:1 G4:1 A4:1 A4:1 G4:2"),
                ClassicPhrase("How I wonder what you are!", "F4:1 F4:1 E4:1 E4:1 D4:1 D4:1 C4:2"),
                ClassicPhrase("Up above the world so high,", "G4:1 G4:1 F4:1 F4:1 E4:1 E4:1 D4:2"),
                ClassicPhrase("Like a diamond in the sky.", "G4:1 G4:1 F4:1 F4:1 E4:1 E4:1 D4:2"),
                ClassicPhrase("Twinkle, twinkle, little star,", "C4:1 C4:1 G4:1 G4:1 A4:1 A4:1 G4:2"),
                ClassicPhrase("How I wonder what you are!", "F4:1 F4:1 E4:1 E4:1 D4:1 D4:1 C4:2")
            )
        ),
        ClassicSong(
            slug = "classic-brother-john",
            title = "Brother John (Frère Jacques)",
            artist = "Традиційна французька пісня",
            genre = "Дитяча",
            bpm = 108,
            rootMidi = 60,
            chords = listOf(
                TONIC, TONIC, TONIC, TONIC, TONIC, TONIC, TONIC, SUBDOMINANT, TONIC, TONIC
            ),
            phrases = listOf(
                ClassicPhrase("Are you sleeping?", "C4:1 D4:1 E4:1 C4:1"),
                ClassicPhrase("Are you sleeping?", "C4:1 D4:1 E4:1 C4:1"),
                ClassicPhrase("Brother John?", "E4:1 F4:1 G4:2"),
                ClassicPhrase("Brother John?", "E4:1 F4:1 G4:2"),
                ClassicPhrase("Morning bells are ringing,", "G4:0.5 A4:0.5 G4:0.5 F4:0.5 E4:1 C4:1"),
                ClassicPhrase("Morning bells are ringing,", "G4:0.5 A4:0.5 G4:0.5 F4:0.5 E4:1 C4:1"),
                ClassicPhrase("Ding, dang, dong.", "C4:1 G3:1 C4:2"),
                ClassicPhrase("Ding, dang, dong.", "C4:1 G3:1 C4:2")
            )
        ),
        ClassicSong(
            slug = "classic-happy-birthday",
            title = "Happy Birthday to You",
            artist = "Патті й Мілдред Гілл (1893)",
            genre = "Святкова",
            bpm = 96,
            rootMidi = 55,
            chords = listOf(TONIC, TONIC, DOMINANT, DOMINANT, TONIC, SUBDOMINANT, DOMINANT, TONIC),
            phrases = listOf(
                ClassicPhrase("Happy birthday to you,", "D4:0.75 D4:0.25 E4:1 D4:1 G4:1 F#4:2"),
                ClassicPhrase("Happy birthday to you,", "D4:0.75 D4:0.25 E4:1 D4:1 A4:1 G4:2"),
                ClassicPhrase("Happy birthday, dear old friend,", "D4:0.75 D4:0.25 D5:1 B4:1 G4:1 F#4:1 E4:1"),
                ClassicPhrase("Happy birthday to you!", "C5:0.75 C5:0.25 B4:1 G4:1 A4:1 G4:2")
            )
        ),
        ClassicSong(
            slug = "classic-ode-to-joy",
            title = "Joyful, Joyful (Ode to Joy)",
            artist = "Л. ван Бетховен, Г. ван Дайк",
            genre = "Класика",
            bpm = 104,
            rootMidi = 60,
            chords = listOf(
                TONIC, TONIC, DOMINANT, TONIC, DOMINANT, TONIC, DOMINANT, TONIC, DOMINANT, TONIC
            ),
            phrases = listOf(
                ClassicPhrase("Joyful, joyful, we adore Thee,", "E4:1 E4:1 F4:1 G4:1 G4:1 F4:1 E4:1 D4:1"),
                ClassicPhrase("God of glory, Lord of love;", "C4:1 C4:1 D4:1 E4:1 E4:1.5 D4:0.5 D4:2"),
                ClassicPhrase("Hearts unfold like flowers before Thee,", "E4:1 E4:1 F4:1 G4:1 G4:1 F4:1 E4:1 D4:1"),
                ClassicPhrase("Opening to the sun above.", "C4:1 C4:1 D4:1 E4:1 D4:1.5 C4:0.5 C4:2")
            )
        )
    )

    fun bySlug(slug: String): ClassicSong? = all.firstOrNull { it.slug == slug }

    fun parseNotes(text: String): List<Pair<Int?, Double>> =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { token ->
            val parts = token.split(':')
            require(parts.size == 2) { "bad token $token" }
            val beats = parts[1].toDouble()
            require(beats > 0) { "bad length $token" }
            if (parts[0] == "R") null to beats else midiOf(parts[0]) to beats
        }

    fun midiOf(name: String): Int {
        val match = NOTE.matchEntire(name) ?: throw IllegalArgumentException("bad note $name")
        val (letter, accidental, octave) = match.destructured
        val shift = when (accidental) {
            "#" -> 1
            "b" -> -1
            else -> 0
        }
        return 12 * (octave.toInt() + 1) + LETTER_SEMITONES[letter[0] - 'A'] + shift
    }

    fun totalBeats(song: ClassicSong): Double =
        INTRO_BEATS + song.phrases.sumOf { phrase -> parseNotes(phrase.notes).sumOf { it.second } } + OUTRO_BEATS

    fun seconds(song: ClassicSong): Int = ceil(totalBeats(song) * 60.0 / song.bpm).toInt() + TAIL_SECONDS

    fun durationMs(song: ClassicSong): Long = seconds(song) * 1000L

    fun melody(song: ClassicSong): ReferenceMelody {
        val beatMs = 60_000.0 / song.bpm
        val notes = ArrayList<MelodyNote>()
        var cursor = INTRO_BEATS
        for (phrase in song.phrases) {
            for ((midi, beats) in parseNotes(phrase.notes)) {
                if (midi != null) {
                    notes.add(MelodyNote((cursor * beatMs).roundToLong(), ((cursor + beats * ARTICULATION) * beatMs).roundToLong(), midi))
                }
                cursor += beats
            }
        }
        return ReferenceMelody(notes)
    }

    fun lines(song: ClassicSong): List<TimedLine> {
        val beatMs = 60_000.0 / song.bpm
        val result = ArrayList<TimedLine>()
        var cursor = INTRO_BEATS
        for (phrase in song.phrases) {
            val tokens = parseNotes(phrase.notes)
            var lead = 0.0
            for ((midi, beats) in tokens) {
                if (midi != null) break
                lead += beats
            }
            result.add(TimedLine(((cursor + lead) * beatMs).roundToLong(), phrase.lyric))
            cursor += tokens.sumOf { it.second }
        }
        return result
    }

    fun lrc(song: ClassicSong): String {
        val rows = ArrayList<String>()
        rows.add(LrcFormatter.stamp(0))
        for (line in lines(song)) rows.add(LrcFormatter.stamp(line.startMs) + line.text)
        val end = ((totalBeats(song) - OUTRO_BEATS / 2) * 60_000.0 / song.bpm).roundToLong()
        rows.add(LrcFormatter.stamp(end))
        return rows.joinToString("\n")
    }

    fun preset(song: ClassicSong): DemoPreset =
        DemoPreset(song.slug, song.bpm, song.rootMidi, minor = false, seconds = seconds(song), chords = song.chords)

    fun presetFor(slug: String): DemoPreset? = bySlug(slug)?.let { preset(it) }

    fun melodyFor(slug: String): ReferenceMelody? = bySlug(slug)?.let { melody(it) }
}
