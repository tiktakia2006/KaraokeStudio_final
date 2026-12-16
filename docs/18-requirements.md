# Вимоги до Karaoke Studio і спосіб їх перевірки

Документ зводить функціональні й нефункціональні вимоги в одну таблицю: де вимога реалізована в коді і чим вона перевіряється. Колонка «Перевірка» розрізняє три випадки: автоматичний тест, який виконано справжнім `kotlinc` (позначено **Kotlin-тест**), тест, який потребує Android (**Android-тест**, у цьому середовищі не запускався), і ручну перевірку на телефоні за протоколом `docs/19-test-protocol.md` (**протокол**).

## Функціональні вимоги

| № | Вимога | Реалізація | Перевірка |
|---|---|---|---|
| FR1 | Каталог пісень із пошуком, жанрами й обраним | `app/src/main/java/com/example/karaokestudio/ui/catalog/CatalogViewModel.kt`, `app/src/main/java/com/example/karaokestudio/data/repository/SongRepository.kt`, `app/src/main/java/com/example/karaokestudio/data/local/dao/SongDao.kt` | Android-тест, протокол (сценарії 28-31) |
| FR2 | Картка пісні, видалення власної пісні | `app/src/main/java/com/example/karaokestudio/ui/detail/SongDetailViewModel.kt` | Android-тест, протокол (сценарій 34) |
| FR3 | Караоке: відтворення, підсвічений текст, транспонування, швидкість, зсув тексту | `app/src/main/java/com/example/karaokestudio/ui/karaoke/KaraokeViewModel.kt`, `app/src/main/java/com/example/karaokestudio/audio/ExoKaraokePlayer.kt`, `app/src/main/java/com/example/karaokestudio/domain/lyrics/LrcParser.kt`, `app/src/main/java/com/example/karaokestudio/domain/lyrics/LyricsTiming.kt` | Kotlin-тест (`LrcParserTest`, `LyricsTimingTest`), протокол |
| FR4 | Запис голосу в WAV і прослуховування запису | `app/src/main/java/com/example/karaokestudio/audio/VoiceRecorder.kt`, `app/src/main/java/com/example/karaokestudio/audio/WavInfo.kt` | Kotlin-тест (`DemoAudioTest` перевіряє читання WAV), протокол (сценарії 24-27) |
| FR5 | Визначення ноти й відхилення в центах у реальному часі | `app/src/main/java/com/example/karaokestudio/domain/pitch/PitchDetector.kt`, `app/src/main/java/com/example/karaokestudio/domain/pitch/PitchFilter.kt`, `app/src/main/java/com/example/karaokestudio/domain/pitch/NoteMath.kt` | Kotlin-тест (`PitchTest`, `PitchFilterTest`, `VoiceRealismTest`), таблиця `docs/20-measured-accuracy.md` |
| FR6 | Оцінка за еталонною мелодією: ноти, ритм, голос | `app/src/main/java/com/example/karaokestudio/domain/scoring/ScoreCalculator.kt`, `app/src/main/java/com/example/karaokestudio/domain/scoring/PitchCredit.kt`, `app/src/main/java/com/example/karaokestudio/domain/melody/ReferenceMelody.kt` | Kotlin-тест (`MelodyScoringTest`, `SingingEndToEndTest`) |
| FR7 | Оцінка участі без еталона, максимум 85 балів | `app/src/main/java/com/example/karaokestudio/domain/scoring/ScoreCalculator.kt` | Kotlin-тест (`MelodyScoringTest`, `ScoreCalculatorTest`) |
| FR8 | Складові результату, режим оцінювання, поради | `app/src/main/java/com/example/karaokestudio/ui/result/ResultScreen.kt`, `app/src/main/java/com/example/karaokestudio/domain/scoring/ScoreAdvice.kt` | Kotlin-тест (`ScoreAdviceTest`), протокол |
| FR9 | Додавання власної пісні: аудіо, текст, обкладинка, метадані | `app/src/main/java/com/example/karaokestudio/ui/addsong/AddSongViewModel.kt`, `app/src/main/java/com/example/karaokestudio/audio/AudioFileManager.kt` | Android-тест, протокол (сценарії 6-17) |
| FR10 | Імпорт MIDI-мелодії з вибором доріжки, зсувом і темпом | `app/src/main/java/com/example/karaokestudio/domain/melody/MidiMelodyParser.kt`, `app/src/main/java/com/example/karaokestudio/domain/melody/MelodyCodec.kt` | Kotlin-тест (`MelodyModelTest`, у тому числі 3000 спотворених файлів) |
| FR11 | Ручна розмітка тексту «торкнись у такт» з переглядом і корекцією | `app/src/main/java/com/example/karaokestudio/domain/lyrics/LyricsTapSync.kt`, `app/src/main/java/com/example/karaokestudio/ui/karaoke/KaraokeViewModel.kt` | Kotlin-тест (`LyricsTapSyncTest`), протокол (сценарій 20) |
| FR12 | Авторський еталон: запис голосу автора і перетворення на ноти | `app/src/main/java/com/example/karaokestudio/domain/melody/VoiceToMelody.kt`, `app/src/main/java/com/example/karaokestudio/ui/karaoke/KaraokeViewModel.kt` | Kotlin-тест (`VoiceToMelodyTest`), протокол |
| FR13 | Класичні пісні з нотами й фонограмою | `app/src/main/java/com/example/karaokestudio/audio/ClassicSongs.kt`, `app/src/main/java/com/example/karaokestudio/audio/DemoAudioGenerator.kt` | Kotlin-тест (`ClassicSongsTest`, `DemoAudioTest`) |
| FR14 | Історія виконань і статистика | `app/src/main/java/com/example/karaokestudio/ui/history/HistoryViewModel.kt`, `app/src/main/java/com/example/karaokestudio/ui/stats/StatsViewModel.kt` | Android-тест, протокол (сценарії 36-37) |
| FR15 | Обліковий запис і синхронізація між пристроями | `app/src/main/java/com/example/karaokestudio/data/online/AccountRepository.kt`, `app/src/main/java/com/example/karaokestudio/data/sync/SyncManager.kt` | Kotlin-тест (`sync_logic_port_test.py`), сервер: 189 тестів, протокол (сценарії 40-41) |
| FR16 | Рейтинг гравців | `app/src/main/java/com/example/karaokestudio/data/online/RankingRepository.kt`, `app/src/main/java/com/example/karaokestudio/ui/ranking/RankingViewModel.kt` | Тести сервера, протокол |
| FR17 | Завантаження запису на сервер лише за дією користувача | `app/src/main/java/com/example/karaokestudio/data/online/RecordingUploader.kt` | Тести сервера, протокол |
| FR18 | Онлайн-пошук тексту (LRCLIB) і метаданих (iTunes) | `app/src/main/java/com/example/karaokestudio/data/online/OnlineSearchRepository.kt` | Android-тест, протокол |
| FR19 | Налаштування: чутливість, мова розпізнавання слів, ехо- і шумоподавлення, рівень підказки мелодії | `app/src/main/java/com/example/karaokestudio/ui/settings/SettingsViewModel.kt`, `app/src/main/java/com/example/karaokestudio/data/settings/SettingsRepository.kt` | Kotlin-тест (`SongAndSettingsTest`) |
| FR20 | Редактор нот (піаноролл) з прослуховуванням і скасуванням дій | `app/src/main/java/com/example/karaokestudio/ui/components/MelodyEditor.kt`, `app/src/main/java/com/example/karaokestudio/domain/melody/MelodyEditing.kt`, `app/src/main/java/com/example/karaokestudio/domain/melody/MelodyRenderer.kt` | Kotlin-тест (`MelodyEditingTest`), протокол (сценарії 51-52) |
| FR21 | Резервна копія й відновлення власних пісень | `app/src/main/java/com/example/karaokestudio/data/backup/LibraryBackup.kt`, `app/src/main/java/com/example/karaokestudio/data/backup/BackupArchive.kt` | Kotlin-тест (`LibraryBackupTest`), протокол (сценарії 53-54) |
| FR22 | Редагування назви, виконавця, жанру й заміна аудіофайла власної пісні | `app/src/main/java/com/example/karaokestudio/ui/detail/SongDetailViewModel.kt`, `app/src/main/java/com/example/karaokestudio/data/repository/SongRepository.kt` | Android-тест, протокол (сценарії 55-56) |
| FR23 | Вирівнювання за часом при оцінюванні | `app/src/main/java/com/example/karaokestudio/domain/scoring/PitchAlignment.kt` | Kotlin-тест (`MelodyScoringTest`) |
| FR24 | Деталізація відхилень за кожною нотою та впевненість визначення висоти | `domain/scoring/ScoreCalculator.kt`, `domain/scoring/NoteBreakdownCodec.kt`, `ui/result/ResultScreen.kt` | Kotlin-тест (`NoteBreakdownCodecTest`, `MelodyScoringTest`), протокол |
| FR25 | Чернетки, затвердження й версійність авторського нотного еталона | `data/local/entity/SongReference.kt`, `data/local/dao/SongReferenceDao.kt`, `data/repository/SongReferenceRepository.kt` | Android-тест (`KaraokeDatabaseTest`), SQLite-перевірка міграції 3→4, протокол |

## Нефункціональні вимоги

| № | Вимога | Як досягається | Перевірка |
|---|---|---|---|
| NFR1 | Основне караоке працює без мережі | Каталог, текст, запис, оцінка й історія локальні (Room, файли). Мережі потребують: онлайн-пошук, обліковий запис, синхронізація, рейтинг, завантаження запису | Протокол (сценарій 39) |
| NFR2 | Приватність голосу | Запис лишається на пристрої; на сервер надсилається лише за явною дією користувача; на сервер не передаються складові оцінки, мелодія й зсув тексту | Огляд коду, тести сервера |
| NFR3 | Стійкість запису | Безпечне завершення потоку, WAV закривається під замком, довжина береться з файлу | Android-тест, протокол (сценарії 24-27) |
| NFR4 | Відновлення даних | Міграції Room 1→2→3→4 зберігають дані; схеми 1–3 у `app/schemas`, схема 4 має бути згенерована Room KSP при повній Android-збірці | `tools/verify/migration_port_test.py` (54 перевірки на SQLite), `MigrationTest` (Android-тест) |
| NFR5 | Відтворюваність оцінки | Версія алгоритму й режим зберігаються з виконанням (`scoringVersion`, `scoreMode`) | Kotlin-тест, огляд коду |
| NFR6 | Сумісність | `minSdk` 26, Android 8.0 і новіші; джерело `VOICE_PERFORMANCE` лише з Android 10 | Протокол на двох пристроях |
| NFR7 | Чесність меж точності | Застосунок не обіцяє нот без еталона, не видає склади за слова, показує лише виміряні складові | Kotlin-тест (`ScoreAdviceTest`, `MelodyScoringTest`) |

## Що входить в обов'язковий обсяг курсової, а що ні

Обов'язково: FR1-FR13, FR19. Бажано: FR14-FR18 і FR20-FR23 (вже реалізовано). Поза обсягом: публічна бібліотека чужих пісень, розділення вокалу з MP3, власна нейромережа розпізнавання співу, інтеграція зі Smule, Sing! Karaoke та StarMaker.
