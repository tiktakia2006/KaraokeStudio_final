# Audit cycle 6 — capture-path diagnostics and pitch verification

## Scope

Continue the microphone work with emphasis on determining whether samples reach the recorder, what capture path Android selected, and how pitch estimation behaves at supported sample rates. This cycle does not certify physical microphones.

## Changes

- `PitchDetector` now uses the full available overlap (`frameSize - maxLag`) for each difference lag instead of discarding half the frame. This retains more samples for the period estimate while keeping every indexed sample inside the frame.
- Added regression coverage for harmonic-rich voice-like tones at 8, 16, 22.05, 44.1 and 48 kHz.
- `VoiceRecorder` exposes the selected capture source (`UNPROCESSED`, `VOICE_PERFORMANCE`, `VOICE_RECOGNITION`, `MIC`) and whether echo cancellation/noise suppression were attached.
- Android's `UNPROCESSED` source is no longer combined with echo-canceller/noise-suppressor effects, preserving the meaning of the unprocessed capture path for pitch diagnostics.

## Verification

- Kotlin source checks: 164 files, 0 errors, 0 warnings.
- Import checks: 0 problems; Android import checks: 0 problems.
- Resource checks: 572 strings, 559 formatting checks, 0 problems.
- Consistency checks: 0 problems; documentation path checks: 446 references, 0 missing.
- Comment check: 228 files, 0 comments in checked formats.
- Call/declaration check: 1,357 calls, 1,235 declarations, 0 problems.
- Migration port: 54/54; sync logic port: 17/17.
- Server: 189/189 tests, 32 suites; coverage 98.93% lines, 93.67% branches, 95.79% functions.
- `tools/verify/measure_pitch.py` completed. For synthetic voice without vibrato: 19/19 notes within 50 cents. For voice with 35-cent vibrato: low, mid and high registers 100% within 50 cents. Weak fundamental and quiet breathy voice scenarios: 100% within 50 cents. Voice mixed with chords: 95.1% within 50 cents (4.9% octave errors). Wide 70-cent vibrato: 100% within 100 cents but 56.7% within 50 cents.
- Independent frequency sweep: 50/50 harmonic-tone cases passed across five supported sample rates. Microphone/pitch direct harness: 53 assertions passed (50 frequency/rate combinations plus silence, clipping and usable-signal classification).

## Known limitations and rejected change

- A separate artificial stress sweep with alternating even harmonics and a very weak odd-harmonic fundamental produced octave-up errors in 34/276 combinations. An experimental octave-correction heuristic improved that artificial case but degraded chord-bleed accuracy from 95.1% to 74.1%, so it was deliberately removed. The current detector prioritizes measured mixed-music robustness over an unsafe heuristic that could make the singer's note wrong by an octave.
- A strong signal or high periodicity clarity is not proof that the singer is singing the intended note. Correctness requires comparison against the selected song's reference melody at the aligned time.
- `tools/verify/run_kotlin_tests.py` exceeded the 300-second execution limit; full Kotlin/JUnit suite is therefore not claimed as passed.
- Android Gradle build, lint, Room schema validation and instrumentation were not run because Android SDK/Gradle distribution access is unavailable in this environment.
- No physical Android microphone was available. Real voice, room noise, loudspeaker bleed, headset/Bluetooth routing, device-specific AGC/NS/AEC, audio focus and latency still require device testing.

## Next validation priority

Run a guided device test with silence, speech, sustained vowels, low/high notes, wrong notes, background music, speaker playback, wired headset and Bluetooth. Record capture source, sample rate, RMS/peak/clipping, detected Hz/note, clarity, reference note, cents error and alignment offset for every case.
