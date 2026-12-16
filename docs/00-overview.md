# Karaoke Studio: концепція, вимоги та архітектура

Тема 18 «Додаток для караоке». Склад команди: 2 розробники. Цей файл описує, що саме збудовано, якими засобами і де межі реалізації. Далі за пунктами завдання: [діаграми](01-diagrams.md), [структура меню](02-menu-structure.md), [інтерфейс](03-ui-design.md), [модель даних](04-data-model.md), [розподіл між двома розробниками](05-team-split.md).

## Концепція

Karaoke Studio дозволяє знайти пісню в каталозі, побачити її текст із підсвічуванням поточного рядка, заспівати під інструментальну доріжку, записати свій голос, отримати оцінку й переглядати історію та статистику. Усе працює офлайн і без сторонніх сервісів: каталог зберігається у Room, налаштування в DataStore, записи в приватному сховищі застосунку.

Інтеграція зі Smule, Sing! Karaoke чи StarMaker **не реалізована**: для цього немає доступного й дозволеного публічного API. Архітектура залишає місце для розширення: джерело пісень ховається за `SongRepository`, тож віддалений каталог можна підключити, не змінюючи екрани та ViewModel.

## Функціональні вимоги

| № | Вимога | Де реалізовано |
|---|---|---|
| FR1 | Перегляд каталогу з фільтром за жанром і сортуванням | `CatalogViewModel`, `CatalogScreen` |
| FR2 | Пошук за назвою та виконавцем, без урахування регістру (включно з кирилицею) | `SongRepository.search`, `SongDao.search`, `SearchViewModel` |
| FR3 | Картка пісні з текстом, жанром, тривалістю й моїми спробами | `SongDetailScreen` |
| FR4 | Відтворення доріжки, пауза, перезапуск, зміна тональності (±6 півтонів), темпу й гучності музики | `ExoKaraokePlayer`, `KaraokeViewModel` |
| FR5 | Текст пісні з підсвічуванням рядка за часовими мітками | `LrcParser`, `LyricsPane` |
| FR6 | Доступ до мікрофона, запис голосу, індикатор рівня | `VoiceRecorder`, `KaraokeScreen` |
| FR7 | Оцінка виконання: за еталонною мелодією (ноти, ритм, голос) або, без неї, лише участь і стійкість тону, максимум 85 балів | `ScoreCalculator` |
| FR8 | Збереження виконань, запису й оцінки в БД | `PerformanceRepository`, `PerformanceDao` |
| FR9 | Історія співу з фільтрами, переглядом результату та видаленням | `HistoryScreen`, `ResultScreen` |
| FR10 | Обране: додавання, видалення, скасування видалення | `FavoriteRepository`, `FavoritesScreen` |
| FR11 | Статистика, що рахується в БД | `PerformanceDao.observeSummary/TopSongs/RecentScores` |
| FR12 | Локальний профіль і налаштування | `SettingsRepository` (DataStore), `ProfileScreen`, `SettingsScreen` |
| FR13 | Початкові демонстраційні дані, позначені як тестові | `DemoData`, `DatabaseSeeder` |
| FR14 | Власні пісні: імпорт аудіофайлу й тексту, видалення | `AddSongScreen`, `AddSongViewModel`, `AudioFileManager.importAudio`, `SongRepository.add/deleteUserSong` |
| FR15 | Поділитися записом голосу | `ResultScreen` (`FileProvider`) |

## Нефункціональні вимоги

| № | Вимога | Як забезпечено |
|---|---|---|
| NFR1 | Запуск на Android 8.0+ (API 26) | `minSdk = 26`, `targetSdk = 35` |
| NFR2 | Робота без мережі та сторонніх сервісів | усі дані локальні, доріжки синтезуються на пристрої |
| NFR3 | Плавний інтерфейс | вся робота з БД і файлами поза головним потоком (Room, `Dispatchers.IO/Default`) |
| NFR4 | Стійкість до помилок | єдиний `UiState` (завантаження, дані, помилка + повтор), перевірка вхідних даних у репозиторіях |
| NFR5 | Збереження стану між запусками | Room і DataStore, див. [модель даних](04-data-model.md) |
| NFR6 | Приватність | запис і дозвіл мікрофона лише за згодою; файли в приватному сховищі, `allowBackup=false` |
| NFR7 | Придатність до командної роботи | шари з чіткими межами, одна фабрика ViewModel як точка інтеграції |
| NFR8 | Тестованість | чиста логіка (`LrcParser`, `ScoreCalculator`) без Android-залежностей; інтерфейс `KaraokePlayer` |

## Що реалізовано, а що ні

| Можливість | Статус | Пояснення |
|---|---|---|
| Каталог, пошук, обране, історія, статистика | Реалізовано | Room + Flow |
| Відтворення доріжки | Реалізовано | Media3 ExoPlayer |
| Текст пісні, синхронізований із музикою | Реалізовано | рядки підсвічуються за часовими мітками в тексті |
| Караоке-ефект: рядок зафарбовується в такт | Реалізовано (наближено) | прогрес усередині рядка інтерполюється між часовими мітками рядків, а не береться з міток окремих слів |
| Запис голосу | Реалізовано | `AudioRecord`, WAV 16 кГц моно, 16 біт; той самий потік звуку йде у файл, в індикатор рівня й у розпізнавання висоти звуку |
| Ефекти | Частково | змінюються тональність і темп **музики**; ефектів на голос (реверберація, луна) немає |
| Оцінювання | Спрощене | рахується частка часу, коли рівень мікрофона перевищував поріг під час рядків із текстом. **Це не аналіз інтонації й не перевірка нот.** У застосунку це прямо сказано |
| Інтеграція з Smule, StarMaker | Не реалізовано | немає доступного дозволеного API; місце для розширення збережене |
| Власні пісні користувача | Реалізовано | імпорт аудіофайлу (mp3, m4a, wav, ogg, flac, до 60 МБ) і тексту (вставка або файл .lrc/.txt); файл копіюється у приватне сховище, пісню можна видалити. Схема БД не змінилась |
| Поділитися записом | Реалізовано | системне меню «Поділитися» через `FileProvider` |
| Пауза під час згортання застосунку | Реалізовано | виконання ставиться на паузу, щоб мікрофон у фоні не записував тишу |

Тестові пісні (позначені «Тест») мають власні короткі тексти й синтезовану музику (арпеджіо з басом і метрономом). Вони створені для демонстрації й не є справжніми піснями, тож авторських прав не порушують.

## Технології

| Призначення | Рішення | Версія в проєкті |
|---|---|---|
| Мова, UI | Kotlin, Jetpack Compose, Material 3 | Kotlin 2.0.21, Compose BOM 2024.12.01 |
| Архітектура | MVVM, односпрямований потік даних, `StateFlow` | Lifecycle 2.8.7 |
| Навігація | Navigation Compose, рядкові маршрути | 2.8.5 |
| Дані | Room (SQLite), KSP | 2.6.1 |
| Налаштування | DataStore Preferences | 1.1.1 |
| Аудіо | Media3 ExoPlayer, `AudioRecord` | Media3 1.5.1 |
| Асинхронність | Kotlin Coroutines, Flow | 1.9.0 |
| Збірка | Android Gradle Plugin, Gradle | AGP 8.7.3, Gradle 8.9, JDK 17 |
| Залежності | ручне DI через `AppContainer` | без Hilt: менше конфігурації, прозоріше для пояснення |

## Шари та потік даних

```
Екран (Compose)  ->  ViewModel  ->  Репозиторій  ->  DAO / DataStore / файли
     ^                  |                                  |
     +---- StateFlow ---+<------------- Flow зі змінами ----+
```

1. Користувач торкається елемента; екран викликає метод ViewModel (`start`, `toggleFavorite`, `onQueryChange`).
2. ViewModel звертається до репозиторіїв, плеєра чи рекордера й оновлює свій `StateFlow`.
3. Репозиторій перевіряє дані та викликає DAO. Запити Room повертають `Flow`, тому будь-яка зміна в БД автоматично приходить на екран.
4. Екран підписується через `collectAsStateWithLifecycle()` і перемальовується. Окремих «оновити» немає.

## Структура проєкту

```
KaraokeStudio/
  settings.gradle.kts, build.gradle.kts, gradle.properties
  gradle/libs.versions.toml, gradle/wrapper/gradle-wrapper.properties
  README.md, docs/ (00-05 + diagrams/)
  app/build.gradle.kts, app/proguard-rules.pro
  app/src/main/AndroidManifest.xml
  app/src/main/res/ (values, drawable, mipmap-anydpi-v26)
  app/src/main/java/com/example/karaokestudio/
    KaraokeApp.kt
    MainActivity.kt
    audio/
      AudioFileManager.kt
      DemoAudioGenerator.kt
      ExoKaraokePlayer.kt
      KaraokePlayer.kt
      VoiceRecorder.kt
    data/local/
      KaraokeDatabase.kt
    data/local/dao/
      FavoriteDao.kt
      PerformanceDao.kt
      SongDao.kt
    data/local/entity/
      FavoriteSong.kt
      Performance.kt
      Recording.kt
      Song.kt
    data/local/model/
      Models.kt
    data/repository/
      FavoriteRepository.kt
      PerformanceRepository.kt
      SongRepository.kt
    data/seed/
      DatabaseSeeder.kt
      DemoData.kt
    data/settings/
      SettingsRepository.kt
    di/
      AppContainer.kt
    domain/lyrics/
      LrcParser.kt
    domain/scoring/
      ScoreCalculator.kt
    ui/
      AppViewModelProvider.kt
      KaraokeAppRoot.kt
    ui/addsong/
      AddSongScreen.kt
      AddSongViewModel.kt
    ui/catalog/
      CatalogScreen.kt
      CatalogViewModel.kt
    ui/common/
      UiState.kt
    ui/components/
      Common.kt
      MusicComponents.kt
      Previews.kt
    ui/detail/
      SongDetailScreen.kt
      SongDetailViewModel.kt
    ui/favorites/
      FavoritesScreen.kt
      FavoritesViewModel.kt
    ui/history/
      HistoryScreen.kt
      HistoryViewModel.kt
    ui/home/
      HomeScreen.kt
      HomeViewModel.kt
    ui/karaoke/
      KaraokeScreen.kt
      KaraokeViewModel.kt
    ui/navigation/
      AppNavHost.kt
      Screen.kt
    ui/profile/
      ProfileScreen.kt
      ProfileViewModel.kt
    ui/result/
      ResultScreen.kt
      ResultViewModel.kt
    ui/search/
      SearchScreen.kt
      SearchViewModel.kt
    ui/settings/
      SettingsScreen.kt
      SettingsViewModel.kt
    ui/stats/
      StatsScreen.kt
      StatsViewModel.kt
    ui/theme/
      Color.kt
      Theme.kt
      Type.kt
  app/src/test/java/...        модульні тести
  app/src/androidTest/java/... інструментальні тести (Room)
```

## Правила чесності реалізації

- Оцінка порівнює співані ноти з еталонною мелодією: вона є в тестових піснях (`DemoMelody`) і в власних піснях, до яких додано MIDI-файл. Без мелодії оцінюється участь і стійкість тону, максимум 85 балів (`docs/13-pitch-scoring.md`).
- Якщо мікрофон недоступний чи дозвіл відхилено, виконання зберігається **без оцінки** (`score = null`), а не з вигаданим числом.
- Власні пісні користувач додає на власну відповідальність: застосунок нічого не завантажує з мережі, а копія файлу лежить лише на цьому пристрої.
- Демонстраційні виконання (`isDemo = true`) позначені в історії та на екрані результату й не мають запису голосу.
- Збірку й тести в середовищі підготовки не запускали: там немає Android SDK та Gradle. Що саме перевірено, описано в [README](../README.md), а порядок першої збірки в [06-first-build.md](06-first-build.md).
