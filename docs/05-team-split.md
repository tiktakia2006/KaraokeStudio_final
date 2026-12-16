# Розподіл роботи: Тарас і Андрій

Проєкт один, а не два окремі застосунки. Межа між вами проходить по **ViewModel**: Андрій віддає стан і дії, Тарас малює їх. Контракт між вами це публічні `StateFlow` і методи ViewModel, а не внутрішня реалізація.

Частину Тараса зроблено легшою свідомо: декларативний інтерфейс без SQL, корутин, аудіо й дозволів. Складніші за логікою речі (база даних, аудіо, оцінювання, екран караоке, усі ViewModel, тести) взяв Андрій.

## 1. Коротко: хто за що

| | Тарас | Андрій |
|---|---|---|
| Роль | інтерфейс і навігація | дані, аудіо, логіка, ViewModel |
| Код | 11 екранів (усі, крім караоке), дизайн-система, превʼю й UI-тести компонентів, навігація, ресурси | Room, DataStore, аудіо, імпорт файлів, оцінювання, **усі ViewModel**, екран караоке, тести, сервер |
| Документи | пункт 2 (меню), пункт 3 (інтерфейс) | пункт 4 (модель даних) |
| Діаграми | компонентів, дерево навігації, послідовність «пошук» | послідовність «запис і збереження», дві діаграми класів, ER |
| Складність | нижча | вища |
| Спільно | головна діаграма послідовності, перша збірка, рев'ю один одного, захист |

Розподіл Kotlin-коду за власниками (непорожні рядки; тести включно):

| Частина | Файлів | Рядків | Частка |
|---|---|---|---|
| Тарас | 21 | 2856 | 49 % |
| Андрій | 42 | 2885 | 49 % |
| Спільні | 2 | 96 | 2 % |

Обсяг Kotlin-коду приблизно однаковий. У Андрія складніша логіка (база даних, аудіо, оцінювання, екран караоке, всі ViewModel, тести, сервер), у Тараса простіші завдання, зате більше роботи з дизайном і двома розділами документації.

## 2. Тарас: інтерфейс і взаємодія

**Відповідає за файли:**
- `ui/theme`, `ui/components`: кольори, типографіка, форми, кнопки, картки, стани помилок і порожніх екранів; сюди ж `Previews.kt` (превʼю в Android Studio);
- UI-тести компонентів: `androidTest/.../ComponentsUiTest.kt`;
- `ui/navigation/AppNavHost.kt`, `ui/KaraokeAppRoot.kt`, `MainActivity.kt`, `res/`, `AndroidManifest.xml`;
- екрани: `HomeScreen`, `CatalogScreen`, `SearchScreen`, `SongDetailScreen`, `AddSongScreen`, `ResultScreen`, `HistoryScreen`, `FavoritesScreen`, `StatsScreen`, `ProfileScreen`, `SettingsScreen`;
- документи `02-menu-structure.md`, `03-ui-design.md`.

**План дій:**
1. Разом з Андрієм зробити першу збірку й запуск на емуляторі (див. [перша збірка](06-first-build.md)).
2. Пройти сценарії С1–С6 з [документа про меню](02-menu-structure.md), для кожного екрана зробити скриншот (потрібні для звіту).
3. Звірити документи 02 і 03 із тим, що видно на екрані; виправити розбіжності в тексті документів чи в коді екрана.
4. Прочитати `ui/theme` і `ui/components`; змінити один колір акценту, щоб побачити, як працює дизайн-система; відкрити `Previews.kt` у режимі Split і побачити зміну без запуску застосунку.
5. Розібрати `AppNavHost` і `KaraokeAppRoot`: маршрути, аргументи, `popUpTo`, нижня панель.
6. Для кожного екрана прочитати його `*Screen.kt` і лише публічну частину відповідного `*ViewModel.kt` (таблиця контрактів нижче).
7. Перевірити тексти інтерфейсу на помилки й одноманітність (усі рядки українською, в одному стилі).
   Окремо пройти екран «Нова пісня» (С7) і «Поділитися записом» (С8).
8. Підготувати розділи звіту «Структура меню» та «Інтерфейс користувача» зі скриншотами.

**Що вивчити до захисту:** Compose (`remember`, стан, `LazyColumn`), Compose Preview і Compose UI Test, Material 3, навігація, ідея MVVM зі сторони екрана (`collectAsStateWithLifecycle`, `UiState`).

**Додаткові завдання, якщо буде вільний час** (брати за бажанням, Андрій передасть): прості `HistoryViewModel`, `FavoritesViewModel`, `StatsViewModel`, `ProfileViewModel` (по 30–50 рядків, без складної логіки).

## 3. Андрій: дані, аудіо та функціональність

**Відповідає за файли:**
- `data/` (Room, репозиторії, DataStore, демо-дані), `domain/` (`LrcParser`, `ScoreCalculator`), `audio/`, `di/`, `KaraokeApp.kt`;
- усі `*ViewModel.kt` та `ui/common/UiState.kt`;
- **`ui/karaoke/KaraokeScreen.kt`**: екран напряму пов'язаний із логікою етапів, дозволом мікрофона й записом. Тарас рецензує його вигляд і за потреби доводить стилі через PR;
- тести (`src/test`, `src/androidTest`);
- сервер `server/`: API, база даних, інтеграції, тести;
- документ `04-data-model.md`.

**План дій:**
1. Перша збірка. Якщо Gradle покаже помилки компіляції, виправити (див. [перша збірка](06-first-build.md)) і зафіксувати зміни одним комітом.
2. Запустити `testDebugUnitTest` та `connectedDebugAndroidTest`, прочитати результат.
3. Перевірити на реальному пристрої в навушниках: мікрофон, запис, відтворення запису, оцінку; за потреби підібрати формулу порогу в `ScoreCalculator.thresholdFor`.
4. Розібрати Room: сутності, зовнішні ключі, `@Relation`, транзакції, `Flow`; переглянути БД у Database Inspector.
5. Розібрати `KaraokeViewModel`: етапи, таймер на 100 мс, збереження.
   Перевірити імпорт власної пісні на пристрої: mp3, m4a, wav, завеликий файл, не аудіо, видалення пісні, «Поділитися записом».
6. Підготувати розділ звіту «Модель даних» та діаграми класів, ER і послідовності «запис і збереження».
7. Підключити CI (workflow уже в `.github/workflows`).

**Що вивчити до захисту:** корутини й `Flow`, Room, `AudioRecord`/Media3, дозволи Android, формула оцінки (частка голосу, влучність у ноти й ритм за еталонною мелодією, режим участі без неї) та її обмеження.

## 4. Спільні завдання

- Перша збірка й запуск (разом, один раз).
- Головна діаграма послідовності та узгодження всіх діаграм із кодом (`python3 tools/verify/check_consistency.py`).
- Взаємна рецензія кожного Pull Request.
- Тест на реальному пристрої: мікрофон, поворот екрана, повторний запуск.
- Звіт: вступ, висновки, оформлення; титульна сторінка (дані студентів вносите ви самі).
- Захист: кожен відповідає на питання за своєю частиною (таблиця в кінці), демонстрація разом.

## 5. Спільні інтерфейси (контракти)

| Контракт | Визначає | Використовує |
|---|---|---|
| Публічні `StateFlow` і методи кожного ViewModel (таблиця нижче) | Андрій | Тарас |
| `UiState<T>` (`Loading`, `Success`, `Error`) | Андрій | Тарас через `UiStateContent` |
| Класи стану: `HomeData`, `CatalogData`, `SongDetailData`, `KaraokeUiState`, `KaraokeEvent`, `PlaybackUi`, `ProfileData` тощо | Андрій | Тарас |
| Сутності, `PerformanceDetails`, `UserStats` | Андрій | Тарас читає їхні поля |
| Маршрути й аргументи (`Screen`, `ARG_SONG_ID`, `ARG_PERFORMANCE_ID`) | Тарас | Андрій читає аргументи з `SavedStateHandle` |
| `KaraokePlayer` | Андрій | `KaraokeViewModel`, `ResultViewModel` |
| `AppViewModelProvider.Factory` | обидва | обидва |

**Правило зміни контракту:** зміну сигнатури чи типу стану оголошуйте другому й оформлюйте окремим PR із префіксом `contract:`.

### Контракти ViewModel і екрана (згенеровано з коду)

| ViewModel | Віддає | Дії (методи) | Екран |
|---|---|---|---|
| `AddSongViewModel` | `state`: `StateFlow<AddSongUiState>`<br>`events`: `Flow<AddSongEvent>` | `onTitleChange(value)`<br>`onArtistChange(value)`<br>`onGenreChange(value)`<br>`onLyricsChange(value)`<br>`onAudioPicked(uri)`<br>`onLyricsFilePicked(uri)`<br>`save()` | `AddSongScreen` |
| `CatalogViewModel` | `state`: `StateFlow<UiState<CatalogData>>` | `retry()`<br>`selectGenre(value)`<br>`changeSort(order)`<br>`toggleFavorite(songId)` | `CatalogScreen` |
| `SongDetailViewModel` | `state`: `StateFlow<UiState<SongDetailData>>`<br>`messages`: `Flow<String>` | `retry()`<br>`toggleFavorite()`<br>`deleteSong(onDone)` | `SongDetailScreen` |
| `FavoritesViewModel` | `state`: `StateFlow<UiState<List<Song>>>` | `retry()`<br>`remove(songId)`<br>`restore(songId)` | `FavoritesScreen` |
| `HistoryViewModel` | `state`: `StateFlow<UiState<HistoryData>>`<br>`messages`: `Flow<String>` | `retry()`<br>`selectFilter(value)`<br>`delete(performanceId)` | `HistoryScreen` |
| `HomeViewModel` | `state`: `StateFlow<UiState<HomeData>>` | `retry()` | `HomeScreen` |
| `KaraokeViewModel` | `state`: `StateFlow<KaraokeUiState>`<br>`events`: `Flow<KaraokeEvent>` | `reload()`<br>`changeSemitones(delta)`<br>`setVolume(percent)`<br>`saveVolume(percent)`<br>`changeSpeed(speed)`<br>`start(useMic)`<br>`togglePause()`<br>`pauseIfSinging()`<br>`restart()`<br>`finish()`<br>`discard()` | `KaraokeScreen` |
| `ProfileViewModel` | `state`: `StateFlow<UiState<ProfileData>>` | `retry()`<br>`validateNickname(name)`<br>`saveNickname(name)` | `ProfileScreen` |
| `ResultViewModel` | `state`: `StateFlow<UiState<PerformanceDetails?>>`<br>`playback`: `StateFlow<PlaybackUi>` | `retry()`<br>`prepareRecording(recording)`<br>`togglePlayback()`<br>`delete(onDone)` | `ResultScreen` |
| `SearchViewModel` | `query`: `StateFlow<String>`<br>`results`: `StateFlow<UiState<SearchResults>>`<br>`favoriteIds`: `StateFlow<Set<Long>>` | `onQueryChange(value)`<br>`isUpToDate(currentQuery, results)`<br>`toggleFavorite(songId)` | `SearchScreen` |
| `SettingsViewModel` | `settings`: `StateFlow<AppSettings>`<br>`messages`: `Flow<String>` | `update(transform)`<br>`clearHistory()`<br>`clearFavorites()`<br>`reloadDemo()` | `SettingsScreen` |
| `StatsViewModel` | `state`: `StateFlow<UiState<UserStats>>` | `retry()` | `StatsScreen` |

## 6. Які файли до кого належать

**Тарас (інтерфейс і навігація)** (32 файлів)

`app/src/androidTest/java/com/example/karaokestudio/ComponentsUiTest.kt`, `app/src/main/AndroidManifest.xml`, `…/MainActivity.kt`, `…/ui/KaraokeAppRoot.kt`, `…/ui/addsong/AddSongScreen.kt`, `…/ui/catalog/CatalogScreen.kt`, `…/ui/components/Common.kt`, `…/ui/components/MusicComponents.kt`, `…/ui/components/Previews.kt`, `…/ui/detail/SongDetailScreen.kt`, `…/ui/favorites/FavoritesScreen.kt`, `…/ui/history/HistoryScreen.kt`, `…/ui/home/HomeScreen.kt`, `…/ui/navigation/AppNavHost.kt`, `…/ui/profile/ProfileScreen.kt`, `…/ui/result/ResultScreen.kt`, `…/ui/search/SearchScreen.kt`, `…/ui/settings/SettingsScreen.kt`, `…/ui/stats/StatsScreen.kt`, `…/ui/theme/Color.kt`, `…/ui/theme/Theme.kt`, `…/ui/theme/Type.kt`, `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `app/src/main/res/values/colors.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values/themes.xml`, `app/src/main/res/xml/file_paths.xml`, `docs/02-menu-structure.md`, `docs/03-ui-design.md`, `docs/diagrams/02-sequence-main-scenario.mermaid`, `docs/diagrams/03-sequence-search.mermaid`

**Андрій (дані, аудіо, логіка, ViewModel, екран караоке, сервер)** (91 файлів)

`app/src/androidTest/java/com/example/karaokestudio/KaraokeDatabaseTest.kt`, `…/KaraokeApp.kt`, `…/audio/AudioFileManager.kt`, `…/audio/DemoAudioGenerator.kt`, `…/audio/ExoKaraokePlayer.kt`, `…/audio/KaraokePlayer.kt`, `…/audio/VoiceRecorder.kt`, `…/data/local/KaraokeDatabase.kt`, `…/data/local/dao/FavoriteDao.kt`, `…/data/local/dao/PerformanceDao.kt`, `…/data/local/dao/SongDao.kt`, `…/data/local/entity/FavoriteSong.kt`, `…/data/local/entity/Performance.kt`, `…/data/local/entity/Recording.kt`, `…/data/local/entity/Song.kt`, `…/data/local/model/Models.kt`, `…/data/repository/FavoriteRepository.kt`, `…/data/repository/PerformanceRepository.kt`, `…/data/repository/SongRepository.kt`, `…/data/seed/DatabaseSeeder.kt`, `…/data/seed/DemoData.kt`, `…/data/settings/SettingsRepository.kt`, `…/di/AppContainer.kt`, `…/domain/lyrics/LrcParser.kt`, `…/domain/scoring/ScoreCalculator.kt`, `…/ui/addsong/AddSongViewModel.kt`, `…/ui/catalog/CatalogViewModel.kt`, `…/ui/common/UiState.kt`, `…/ui/detail/SongDetailViewModel.kt`, `…/ui/favorites/FavoritesViewModel.kt`, `…/ui/history/HistoryViewModel.kt`, `…/ui/home/HomeViewModel.kt`, `…/ui/karaoke/KaraokeScreen.kt`, `…/ui/karaoke/KaraokeViewModel.kt`, `…/ui/profile/ProfileViewModel.kt`, `…/ui/result/ResultViewModel.kt`, `…/ui/search/SearchViewModel.kt`, `…/ui/settings/SettingsViewModel.kt`, `…/ui/stats/StatsViewModel.kt`, `app/src/test/java/com/example/karaokestudio/LrcParserTest.kt`, `app/src/test/java/com/example/karaokestudio/ScoreCalculatorTest.kt`, `app/src/test/java/com/example/karaokestudio/SongAndSettingsTest.kt`, `docs/04-data-model.md`, `docs/diagrams/04-sequence-recording-and-saving.mermaid`, `server/ (47 файлів)`

**Спільні та інтеграційні файли** (42 файлів)

`.github/workflows/android.yml`, `.github/workflows/server.yml`, `.gitignore`, `README.md`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `…/ui/AppViewModelProvider.kt`, `…/ui/navigation/Screen.kt`, `build.gradle.kts`, `docs/00-overview.md`, `docs/01-diagrams.md`, `docs/05-team-split.md`, `docs/06-first-build.md`, `docs/07-status-and-roadmap.md`, `docs/diagrams/01-component.mermaid`, `docs/diagrams/05-class-data-layer.mermaid`, `docs/diagrams/06-class-karaoke-logic.mermaid`, `docs/diagrams/07-er-model.mermaid`, `docs/diagrams/08-navigation-tree.mermaid`, `docs/diagrams/09-sequence-add-song.mermaid`, `docs/diagrams/mermaid-bw.json`, `docs/diagrams/mermaid-config.json`, `docs/diagrams/ui/t1-component.mmd`, `docs/diagrams/ui/t2a-seq-find.mmd`, `docs/diagrams/ui/t2b-seq-sing.mmd`, `docs/diagrams/ui/t3-seq-search.mmd`, `docs/diagrams/ui/t4-seq-favorite.mmd`, `docs/diagrams/ui/t5a-class-nav.mmd`, `docs/diagrams/ui/t5b-class-state.mmd`, `docs/diagrams/ui/t6-dataflow.mmd`, `docs/diagrams/ui/t7-nav.mmd`, `docs/diagrams/ui/t8-er.mmd`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `gradle.properties`, `settings.gradle.kts`, `tools/verify/README.md`, `tools/verify/check_calls.py`, `tools/verify/check_consistency.py`, `tools/verify/check_imports.py`, `tools/verify/check_kotlin.py`, `tools/verify/run_kotlin_tests.py`

## 7. Організація інтеграції

1. **Крок 0, разом.** Домовитися про контракти. Цей репозиторій уже є результатом такої домовленості.
2. **Крок 1, паралельно.** Андрій перевіряє й доводить дані, аудіо, логіку, тести; Тарас перевіряє й доводить екрани, спираючись на контракти.
3. **Крок 2, інтеграція.** Реєстрація нових ViewModel в `AppViewModelProvider`, прогін сценаріїв С1–С6.
4. **Крок 3, разом.** Виправлення знахідок, тест на пристрої, підготовка до захисту.

Гілки: `main` захищена, зміни тільки через Pull Request з рецензією іншого; короткі гілки `feature/ui-…` (Тарас), `feature/data-…` (Андрій), `contract/…`, `fix/…`. Щоранку `git pull --rebase origin main`.

## 8. Як уникнути конфліктів у Git

| Практика | Навіщо |
|---|---|
| Кожен змінює лише свої файли (розділ 6); чужі лише через PR власнику | не редагуєте один файл удвох |
| Один екран = один файл, один ViewModel = один файл | немає великих «спільних» файлів |
| `AppViewModelProvider.kt`: блоки `initializer` згруповані за розділами; новий додається окремим блоком у кінці свого розділу | конфлікти зводяться до сусідніх рядків |
| Залежності (`libs.versions.toml`, `build.gradle.kts`) змінює той, хто їх додає, окремим PR `deps:`, який зливається одразу | немає конфліктів версій |
| Зміна схеми БД лише Андрієм: збільшити `version`, написати міграцію, закомітити новий `app/schemas/*.json` | історія схеми в репозиторії |
| Не комітити `local.properties`, `build/`, `.idea/` (уже в `.gitignore`) | немає «чужих» шляхів |
| Однаковий стиль (`kotlin.code.style=official`, Reformat Code перед комітом) | немає шуму в diff |
| Префікси комітів `ui:`, `data:`, `audio:`, `docs:`, `contract:`; PR до ~300 рядків | швидка рецензія |

## 9. Як перевірити сумісність частин

| Перевірка | Команда / дія | Що доводить |
|---|---|---|
| Збірка | `gradle assembleDebug` (або `./gradlew`, якщо створено wrapper) | типи й сигнатури контрактів збігаються |
| Модульні тести | `testDebugUnitTest` | чиста логіка працює |
| Тести БД | `connectedDebugAndroidTest` (емулятор) | запити, транзакції, ключі |
| Статика без SDK | `python3 tools/verify/check_kotlin.py`, `check_consistency.py` | пакети, імпорти, діаграми, маршрути, фабрика ViewModel |
| Алгоритми | `python3 tools/verify/run_kotlin_tests.py` | голос, ноти, мелодія, MIDI, оцінка, парсер тексту, генератор аудіо |
| Сценарії | С1–С6 з документа 02 | частини працюють разом |
| Автоматично | GitHub Actions (`.github/workflows/android.yml`) | збірка й тести на кожен push |

## 10. Підготовка до захисту

| Питання | Коротка відповідь | Відповідає |
|---|---|---|
| Чому MVVM і `StateFlow`? | екран не знає про дані, стан змінюється в одному місці, поворот екрана його не губить | Тарас |
| Як працює навігація? | `NavHost` зі строковими маршрутами; нижня панель лише на 5 вкладках; караоке виймається зі стека після збереження | Тарас |
| Чому нижня панель і п'ять вкладок? | рекомендація Material (3–5 розділів), досяжність великим пальцем, стан вкладок зберігається | Тарас |
| Як побудована дизайн-система? | токени кольорів, типографіка, форми, спільні компоненти; контраст розраховано | Тарас |
| Як екран отримує дані? | `collectAsStateWithLifecycle` на `StateFlow<UiState>`; завантаження, помилка й повтор показує `UiStateContent` | Тарас |
| Як підсвічується рядок тексту? | `LrcParser` розбирає мітки, ViewModel кожні 100 мс питає позицію плеєра, `indexAt` бінарним пошуком знаходить рядок | Андрій |
| Як отримуємо дозвіл на мікрофон? | `RequestPermission` перед стартом; відмова вимикає мікрофон, виконання без оцінки | Андрій |
| Чому Room, а не SQLite напряму? | перевірка SQL на етапі компіляції, `Flow` для автооновлення, транзакції | Андрій |
| Чому `Recording` окремо? | зв'язок 1 : 0..1, метадані файлу не засмічують `performances` | Андрій |
| Як працює пошук кирилицею? | `LIKE` в SQLite чутливий до регістру для кирилиці, тому зберігаємо `searchKey` у нижньому регістрі й нормалізуємо запит | Андрій |
| Як рахується оцінка? | частка замірів (кожні 100 мс) у рядках із текстом, де голос вищий за поріг, зважена влучністю в ноти мелодії й ритмом (алгоритм YIN, `docs/13-pitch-scoring.md`); для власних пісень без MIDI лише участь і стійкість тону, до 85 балів | Андрій |
| Чому оцінка може бути порожньою? | без мікрофона міряти нічого, `NULL` чесніше за вигадане число | Андрій |
| Як гарантуєте цілісність збереження? | виконання й запис в одній транзакції, зовнішні ключі з каскадом | Андрій |
| Як додається власна пісня? | `OpenDocument` дає файл, `importAudio` копіює його в приватне сховище з обмеженням розміру й визначає тривалість, `SongRepository.add` перевіряє дані й пише рядок у БД | Андрій |
| Чому файл копіюється? | щоб пісня працювала після перезапуску й не залежала від дозволу на чужий файл | Андрій |
| Що з правами на пісні? | демо-пісні мають власні тексти й синтезовану музику, позначені «Тест» | Тарас |
| Чому немає інтеграції зі Smule? | немає доступного дозволеного API; місце для розширення це `SongRepository` | Тарас |
| Чому оцінка не порівнює мелодію нота в ноту? | для власних пісень немає еталонної мелодії; для тестових оцінюється влучність у акорди й лад (див. `13-pitch-scoring.md`) | Андрій |

## 11. Якщо навантаження виявиться нерівним

Тарас бере прості ViewModel (розділ 2) і документ 01 повністю. Або навпаки: Андрій віддає Тарасу `ResultViewModel` чи `SettingsViewModel`. Змінюйте розподіл тільки оголосивши це в чаті й оновивши таблицю власників.

## 12. Розділи 5–8: розподіл

Межа проходить там, де й раніше: Тарас відповідає за інтерфейс, Андрій за дані, мережу й сервер.

| | Тарас | Андрій |
|---|---|---|
| Код | `AccountScreen`, `SyncComponents` (смуга стану), оновлення каталогу в `CatalogScreen`, рейтинг у `SongDetailScreen`, `RankingScreen`, картка «Запис на сервері» у `ResultScreen`, картка «Дані з інтернету» й діалоги в `AddSongScreen`, `CoverArt` із зображеннями з інтернету, діалог калібрування в `SettingsScreen`, анімації й обмеження ширини в `AppNavHost`, адміністративна сторінка `server/src/pages/admin.js` | `data/remote`, `data/sync`, `data/online`, `data/network`, міграція Room, `OutboxDao`, `MicCalibration`, весь `server/` окрім адмін-сторінки, `deploy/`, тести |
| Документи | пункти 2 і 3, частини пунктів 5–8 про інтерфейс (`diagrams/ui`) | пункти 4–8 в частині мережі, баз даних і сервера |

Файли `ui/AppViewModelProvider.kt`, `di/AppContainer.kt`, `ui/navigation/Screen.kt`, `app/build.gradle.kts` лишаються спільними й змінюються лише разом.
