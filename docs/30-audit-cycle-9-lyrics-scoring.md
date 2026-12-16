# Audit cycle 9 — more conservative lyric matching

## Goal

Reduce false-positive lyric adherence when Android SpeechRecognizer returns extra, substituted, or only approximately matching words. This cycle improves the comparison layer; it does not replace Android's acoustic speech model and does not claim singing transcription is solved.

## Changes

- Normalize recognized and expected text with Unicode NFKC before tokenization and normalize Ukrainian apostrophe variants.
- Keep one-to-one, order-preserving alignment. A heard token cannot satisfy multiple expected words and a reordered phrase cannot receive full coverage.
- Separate exact matches from approximate inflection/ASR matches. Approximate matches receive reduced credit (0.7 weight) rather than being treated as fully correct.
- Calculate a precision/recall F1 score: missing expected words reduce recall; unrelated inserted words reduce precision. This prevents a phrase with all expected words plus many unrelated words from receiving a perfect line score.
- Expose the line's percentage, matched/expected count, inserted-token count, and approximate-match count beside completed lyrics.
- Increment app version to 2.5.0 (versionCode 25).

## Verification

- Standalone Kotlin harness: 7/7 checks passed for Unicode apostrophes, clean phrase, inserted unrelated word, approximate inflection, unrelated substitution, ordered one-to-one matching, and low-coverage phrase.
- Kotlin structural check: 165 files, 0 errors, 0 warnings.
- Import check: 165 files, 626 known symbols, 0 problems.
- Android import check: 0 problems.
- Resource check: 573 strings and 560 formatting checks, 0 problems.
- Consistency check: 0 problems.
- Documentation path check: 447 references, 0 missing.
- Call/declaration check did not finish within the execution limit; it is not reported as passed.
- Android Gradle build, complete Kotlin/JUnit suite, microphone concurrency, and singing word-error-rate tests on physical devices remain unverified.

## Interpretation and limitations

The score is an approximate text-adherence indicator, not proof of what the singer said. The system still relies on the Android recognition service, which may stream audio remotely, may not support continuous recognition efficiently, and may perform poorly on sustained singing, accompaniment, reverberation, or overlapping voices. On-device availability and supported language depend on the device/service. The UI must not present this metric as a definitive correctness verdict.

## Next validation

Create a manually transcribed Ukrainian/English singing test set on at least two Android devices, with speaker playback and headphones. Record substitutions, deletions, insertions, WER, line-level false-positive rate, and microphone capture conflicts. Compare ASR output with human transcripts before changing the fuzzy-match weight again.
