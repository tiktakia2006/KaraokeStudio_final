# Audit cycle 5 — microphone signal diagnostics

## Goal

Make microphone troubleshooting observable instead of treating a non-zero input level as proof that the app correctly hears singing. This cycle adds signal-level diagnostics to the live microphone check and karaoke session.

## Changes

- Added `MicSignalQuality`, a pure PCM analyzer reporting RMS level, peak level, clipping percentage, DC offset, and a coarse signal state (`NO_DATA`, `TOO_QUIET`, `USABLE`, `CLIPPING`).
- `VoiceRecorder` publishes the latest raw-capture signal snapshot independently of the filtered pitch-analysis stream.
- Karaoke UI exposes the signal state and numeric levels during the microphone check. It warns about quiet capture and clipping.
- UI also displays the detector's periodicity clarity value, explicitly labelled as a signal-quality indicator, not a probability or a score for singing correctness.
- Added regression tests for silence, usable tone, clipping, partial buffers, and empty input.

## Verification

- `tools/verify/check_kotlin.py`: 164 Kotlin files, 0 errors, 0 warnings.
- `tools/verify/check_imports.py`: 0 problems.
- `tools/verify/check_android_imports.py`: 0 problems.
- `tools/verify/check_resources.py`: 572 strings, 559 format checks, 0 problems.
- `tools/verify/check_consistency.py`: 0 problems.
- `tools/verify/check_doc_paths.py`: 439 file references, 0 missing.
- Direct Kotlin harness for `MicSignalQuality`: 5/5 assertions passed.
- Server `npm test`: 189/189 tests passed across 32 suites.

## Important limitations

- PCM signal quality only proves that samples are reaching the recorder at a usable level. It does not prove that the samples contain the user's voice, that the singer is singing the intended melody, or that the detected fundamental frequency is correct in every acoustic environment.
- The periodicity clarity value is an algorithmic clarity metric, not a statistically calibrated confidence probability.
- A real Android-device test is still required with silence, speech, sustained vowels, low/high notes, background music, loud playback bleed, wired/Bluetooth headphones, and deliberately incorrect notes. This environment has no Android SDK/device, so Gradle instrumentation and physical microphone validation were not performed.
- Do not use the signal status alone to certify a successful singing session. The next step is a guided calibration/test mode with known reference tones and a pitch-by-pitch diagnostic log, followed by device validation.
