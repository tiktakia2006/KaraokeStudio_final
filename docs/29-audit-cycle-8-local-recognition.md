# Audit cycle 8 — local-first recognition and safer lyric checks

## Scope

Continue the lyric-recognition work without claiming singing transcription is solved. The project still uses Android `SpeechRecognizer`; it does not bundle a singing-specific acoustic model.

## Changes

- On Android 12 (API 31) and newer, prefer the on-device recognizer when the platform reports one is available. This can reduce dependence on network recognition and keep processing local, subject to the installed service and supported language pack.
- If the local recognizer explicitly reports that the requested language is unsupported or unavailable, switch once to the standard Android recognizer. This avoids silently giving up when an on-device `uk-UA` pack is missing.
- Guard recognition restarts so multiple callback paths cannot queue overlapping `startListening` calls; ignore late callbacks from a recognizer instance that has already been replaced.
- Ignore invalid, negative, or non-finite confidence values when choosing among recognition alternatives; if no valid confidence is supplied, retain the platform's first-ranked hypothesis.
- Expand regression cases for unrelated similar-length words, inserted/repeated tokens, punctuation, mixed case, and language selection.
- Show the latest recognised phrase directly in the karaoke screen (`Почуло: …`), capped at 100 characters. This lets the singer notice immediately when the recognizer hears different words instead of hiding recognition output behind a later line score. The preview is explicitly only what Android recognised, not a verified transcript.
- Increment Android app version to 2.4.0 (versionCode 24).

## Verification

- Focused Kotlin harness: 8/8 assertions passed for word normalization, ordered one-to-one matching, conservative inflection tolerance, punctuation handling and language selection.
- Kotlin structural check: 165 files, 0 errors, 0 warnings.
- Import checks: 0 problems; Android import checks: 0 problems.
- Resource checks: 573 strings and 560 format checks, 0 problems.
- Consistency checks: 0 problems; documentation path checks: 447 references, 0 missing.
- Call/declaration check: 1,368 calls, 1,246 declarations, 0 problems.
- SQLite migration harness: 54/54; sync-logic harness: 17/17.
- Server test suite: 189/189 across 32 suites. The separate coverage run exceeded the time limit and is not reported as complete.
- The full Kotlin/JUnit runner exceeded its 300-second limit. This is not a passing full-suite result.
- Android Gradle build and real-device recognition remain unverified in this environment.

## Limitations and next test

The on-device-first route is only a selection/fallback improvement; it does not improve the acoustic model's ability to understand singing. It depends on Android service implementation, language-pack availability, and device routing. The standard recognizer may use a network service. Real Ukrainian and English singing must be tested on at least two Android devices, with and without headphones, against a manually transcribed sample set. Measure word error rate (WER), substitutions, insertions, deletions, and the percentage of lines incorrectly marked as matching. Until that is done, word checking remains experimental and must not be used as a definitive correctness verdict.
