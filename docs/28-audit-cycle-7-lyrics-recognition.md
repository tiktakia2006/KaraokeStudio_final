# Audit cycle 7 — lyric recognition safeguards

## Scope

This cycle targets the user's concern that the singer may be singing different words from the displayed lyrics. The existing implementation uses Android's system `SpeechRecognizer`; it is not a dedicated singing-voice transcription model. It must therefore be presented as experimental and approximate, not as ground-truth transcription.

## Changes

- Word comparison now uses a longest-common-subsequence alignment. Words must occur in the expected order, and one recognised token cannot satisfy multiple lyric tokens. This removes the prior bag-of-words false-positive where a line could score well even when its words were sung in reverse order.
- Fuzzy matching for longer words now also requires a sufficiently long common prefix. This retains modest Ukrainian inflection tolerance while rejecting unrelated words that happen to be close under edit distance alone.
- The Android recognizer requests up to three hypotheses and selects the highest-confidence alternative when the platform supplies a confidence array; it falls back to the platform's first-ranked hypothesis when confidence is absent or invalid.
- Settings and result hints explicitly explain that system speech recognition is designed primarily for speech, can misrecognise singing, sustained vowels and backing tracks, and must be treated as an approximate signal rather than proof of correct/incorrect lyrics.

## Verification

- Standalone Kotlin harness for token normalization, ordered matching, inflection tolerance and false-positive rejection: 5/5 assertions passed.
- Kotlin structural check: 164 files, 0 errors, 0 warnings.
- Import checks: 0 problems; Android import checks: 0 problems.
- Resource checks: 572 strings and 559 format checks, 0 problems.
- Consistency checks: 0 problems; documentation path checks: 447 references, 0 missing.
- Call/declaration check: 1,357 calls, 1,236 declarations, 0 problems.
- Full Kotlin/JUnit runner again exceeded the 300-second timeout; no claim that the full suite passed.
- Android build, on-device speech recognition, real singing transcription accuracy, and simultaneous AudioRecord/SpeechRecognizer behavior remain unverified in this environment.

## Important limitation

This cycle improves how recognised words are compared and how platform hypotheses are selected. It does not add a new singing-specific acoustic model. The actual words heard depend on Android's speech recognition service, its language model, device support, network/offline language packs, microphone routing, accompaniment bleed and singer articulation. Reliable word-level singing transcription needs a dedicated singing ASR model or a separately validated service and a device test corpus. The UI now states this limitation instead of implying exact recognition.
