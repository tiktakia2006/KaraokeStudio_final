# Пункт 4. Проєктування та реалізація моделей даних

Сховища: **Room (SQLite)** для пісень, виконань, записів і обраного; **DataStore** для профілю та налаштувань; **приватні файли** для аудіозаписів. Версія схеми БД: 4 (версія 2 додала ідентифікатори для синхронізації й чергу змін, версія 3 — складові оцінки, мелодію й зсув тексту, версія 4 — версійні нотні еталони та деталізацію помилок по нотах, див. `09-local-database.md`). Збереження даних на сервері описано в `11-server-architecture.md`.

## Концептуальна модель

![ER-діаграма бази даних Karaoke Studio](diagrams/png/07-er-model.png)

Вихідний код (`docs/diagrams/07-er-model.mermaid`):

```mermaid
erDiagram
    SONGS ||--o{ PERFORMANCES : "виконується"
    SONGS ||--o{ SONG_REFERENCES : "має еталони"
    SONGS ||--o| FAVORITE_SONGS : "додається в обране"
    PERFORMANCES ||--o| RECORDINGS : "має запис"
    SONGS ||--o{ SYNC_OUTBOX : "slug у черзі"
    PERFORMANCES ||--o{ SYNC_OUTBOX : "clientId у черзі"

    SONGS {
        INTEGER id PK
        TEXT title
        TEXT artist
        INTEGER durationMs
        TEXT lyrics
        TEXT audioSource
        TEXT coverSource "може бути NULL, градієнт або https-адреса"
        TEXT genre
        INTEGER isDemo
        TEXT searchKey
        TEXT slug "UNIQUE, NULL для власних пісень"
        INTEGER remoteUpdatedAt "мітка каталогу сервера"
    }
    SONG_REFERENCES {
        INTEGER id PK
        INTEGER songId FK
        INTEGER version
        TEXT melodyData
        TEXT source
        TEXT status
        REAL confidence
        TEXT authorName
        INTEGER createdAt
        INTEGER approvedAt
    }
    PERFORMANCES {
        INTEGER id PK
        INTEGER songId FK
        INTEGER performedAt
        INTEGER durationMs
        INTEGER score "NULL, якщо без оцінки"
        INTEGER isDemo
        TEXT clientId "UNIQUE, ідентифікатор для сервера"
        REAL pitchConfidence
        TEXT noteBreakdown
        INTEGER referenceId
        INTEGER referenceVersion
    }
    RECORDINGS {
        INTEGER id PK
        INTEGER performanceId FK "UNIQUE"
        TEXT filePath
        INTEGER sizeBytes
        INTEGER durationMs
        INTEGER createdAt
    }
    FAVORITE_SONGS {
        INTEGER songId PK, FK
        INTEGER addedAt
    }
    SYNC_OUTBOX {
        INTEGER id PK
        TEXT type "favorite або performance"
        TEXT entityKey "slug або clientId, UNIQUE разом із type"
        TEXT op "upsert або delete"
        INTEGER changedAt
        INTEGER attempts
    }
```

| Зв'язок | Кратність | Поведінка |
|---|---|---|
| `songs` → `performances` | 1 : 0..* | пісню можна виконувати багато разів; видалення пісні каскадно видаляє її виконання |
| `songs` → `song_references` | 1 : 0..* | кожна редакція нотного еталона належить одній пісні; видалення пісні каскадно видаляє її еталони |
| `performances` → `recordings` | 1 : 0..1 | запис існує лише для виконання з мікрофоном і зі ввімкненим «Зберігати записи» |
| `songs` → `favorite_songs` | 1 : 0..1 | пісня або в обраному, або ні |
| `sync_outbox` → `songs`, `performances` | логічний зв'язок за `slug` і `clientId` | зовнішніх ключів немає навмисно: запис про видалення має пережити видалену сутність |

Чому саме так:

- **`recordings` окремо від `performances`.** Метадані файлу (шлях, розмір) не потрібні виконанню без запису. Окрема таблиця з унікальним `performanceId` не створює порожніх колонок і чітко виражає «0..1».
- **Ключ обраного `songId`.** Природний ключ гарантує, що пісня не потрапить в обране двічі, а `id` не потрібен.
- **`score` може бути `NULL`.** Виконання без мікрофона не має оцінки; вигадувати число неправильно. SQL `AVG` і `MAX` ігнорують `NULL`, тому середнє не псується.
- **Окремої таблиці користувача й налаштувань немає.** Профіль це одне ім'я, налаштування це кілька значень: реляційна таблиця тут зайва, а DataStore простіший і безпечніший.
- **`searchKey`.** SQLite `LIKE` не ігнорує регістр для кирилиці, тому назва й виконавець у нижньому регістрі зберігаються окремою колонкою, а запит нормалізується в Kotlin.
- **`isDemo`.** Тестові пісні та демонстраційні виконання можна показати з міткою й, за потреби, видалити, не чіпаючи даних користувача.
- **`slug`.** Стабільний ідентифікатор пісні між пристроями й сервером. Числові `id` в кожному пристрої свої, тому для синхронізації вони непридатні. Унікальний індекс допускає кілька `NULL`, тож власні пісні користувача (без `slug`) не конфліктують між собою й на сервер не потрапляють.
- **`clientId`.** Випадковий UUID, який пристрій присвоює виконанню під час створення. За ним сервер впізнає виконання, і повторне відправлення того самого запису не створює дубля.
- **`sync_outbox`.** Черга змін, що чекають відправлення. Унікальна пара `(type, entityKey)` зводить усі зміни однієї сутності до останньої: якщо користувач тричі перемкнув сердечко офлайн, на сервер піде одна зміна.

## Таблиці полів


### `song_references` (клас `SongReference`)

| Поле | Kotlin | SQLite | Обмеження | Призначення |
|---|---|---|---|---|
| `id` | `Long` | INTEGER | **PK**, автоінкремент | ідентифікатор редакції еталона |
| `songId` | `Long` | INTEGER | **FK** → `songs.id`, CASCADE | композиція-власник |
| `version` | `Int` | INTEGER | NOT NULL, UNIQUE разом із `songId` | послідовний номер редакції |
| `melodyData` | `String` | TEXT | NOT NULL | закодована нотна послідовність |
| `source` | `String` | TEXT | NOT NULL | `VOICE_CAPTURE`, `MIDI` або `MANUAL` |
| `status` | `String` | TEXT | NOT NULL | `DRAFT`, `APPROVED` або `ARCHIVED` |
| `confidence` | `Float?` | REAL | NULL дозволено | впевненість автоматичного визначення; NULL після ручного редагування |
| `authorName` | `String` | TEXT | NOT NULL | ім'я автора еталона |
| `createdAt` | `Long` | INTEGER | NOT NULL | час створення |
| `approvedAt` | `Long?` | INTEGER | NULL дозволено | час затвердження |

У межах однієї пісні унікальна пара `(songId, version)` не дозволяє дублювати номер редакції. Міграція Room 3→4 переносить старе непорожнє `songs.melody` у затверджений еталон v1 із джерелом `MIDI`. `SongReferenceDao.approveDraft()` в одній Room-транзакції архівує попередній затверджений еталон і затверджує вибрану чернетку. Старі результати зберігають `referenceId` та `referenceVersion`, якщо вони були створені після введення цієї моделі; історичні виконання не отримують посилання заднім числом.

### `songs` (клас `Song`)

| Поле | Kotlin | SQLite | Обмеження | Призначення |
|---|---|---|---|---|
| `id` | `Long` | INTEGER | **PK**, автоінкремент | ідентифікатор |
| `title` | `String` | TEXT | NOT NULL | назва |
| `artist` | `String` | TEXT | NOT NULL | виконавець |
| `durationMs` | `Long` | INTEGER | NOT NULL | тривалість у мс |
| `lyrics` | `String` | TEXT | NOT NULL | текст у форматі `[mm:ss.xx]рядок` |
| `audioSource` | `String` | TEXT | NOT NULL | `demo:<slug>` (тестова), `file://…` (імпортована користувачем) або `https://…` (пісня із сервера) |
| `coverSource` | `String?` | TEXT | NULL | `gradient:<n>` (згенерована обкладинка) або `https://…` (обкладинка з iTunes) |
| `genre` | `String` | TEXT | NOT NULL | жанр (за замовчуванням «Інше») |
| `isDemo` | `Boolean` | INTEGER | NOT NULL | 1 для тестових пісень |
| `searchKey` | `String` | TEXT | NOT NULL | «назва виконавець» у нижньому регістрі |
| `slug` | `String?` | TEXT | NULL, **UNIQUE** | ідентифікатор пісні каталогу сервера; `NULL` для власних пісень |
| `remoteUpdatedAt` | `Long` | INTEGER | NOT NULL, типово 0 | мітка зміни пісні на сервері |
| `melody` | `String?` | TEXT | NULL | еталонна мелодія з MIDI у форматі `початок,тривалість,нота;…`; лише на цьому пристрої |
| `lyricsOffsetMs` | `Long` | INTEGER | NOT NULL, типово 0 | зсув тексту, від -5000 до 5000 мс; лише на цьому пристрої |

### `performances` (клас `Performance`)

| Поле | Kotlin | SQLite | Обмеження | Призначення |
|---|---|---|---|---|
| `id` | `Long` | INTEGER | **PK**, автоінкремент | ідентифікатор |
| `songId` | `Long` | INTEGER | **FK** → `songs.id`, CASCADE, індекс | пісня |
| `performedAt` | `Long` | INTEGER | NOT NULL, індекс | момент початку (epoch мс) |
| `durationMs` | `Long` | INTEGER | NOT NULL, понад 0 (перевіряє репозиторій) | скільки співали |
| `score` | `Int?` | INTEGER | NULL, 0..100 (перевіряє репозиторій) | оцінка або «без оцінки» |
| `isDemo` | `Boolean` | INTEGER | NOT NULL | демонстраційне виконання |
| `clientId` | `String` | TEXT | NOT NULL, **UNIQUE** | UUID виконання для сервера |
| `pitchAccuracy` | `Float?` | REAL | NULL, 0..1 | середня влучність у MIDI-ноти серед кадрів, де висоту вдалося визначити |
| `voiceShare` | `Float?` | REAL | NULL, 0..1 | частка активних голосових кадрів у ділянках, що аналізуються |
| `lineMatch` | `Float?` | REAL | NULL, 0..1 | приблизна відповідність кількості складів у рядках тексту |
| `rhythmAccuracy` | `Float?` | REAL | NULL, 0..1 | наближена відповідність ритму еталонної мелодії |
| `toneSteadiness` | `Float?` | REAL | NULL, 0..1 | частка стабільних голосових кадрів у режимі участі |
| `wordMatch` | `Float?` | REAL | NULL, 0..1 | окрема експериментальна метрика системного розпізнавання слів |
| `pitchCoverage` | `Float?` | REAL | NULL, 0..1 | частка активних голосових кадрів, у яких знайдено висоту |
| `scoreMode` | `String?` | TEXT | NULL | `MELODY` або `PARTICIPATION` |
| `scoringVersion` | `Int` | INTEGER | NOT NULL, типово 0 | версія формули оцінювання |
| `timingShiftMs` | `Long?` | INTEGER | NULL | оцінений стабільний часовий зсув співу |
| `pitchConfidence` | `Float?` | REAL | NULL, 0..1 | впевненість визначення основної частоти |
| `noteBreakdown` | `String?` | TEXT | NULL | версійований список метрик кожної еталонної ноти |
| `referenceId` | `Long?` | INTEGER | NULL | логічний ідентифікатор використаного `SongReference` (не SQL FK) |
| `referenceVersion` | `Int?` | INTEGER | NULL | номер редакції еталона, за якою обчислено результат |

Складові зберігаються локально разом із виконанням. Серверний рейтинг зберігає загальний бал, а не повну історію нотних вимірювань або сирі голосові кадри.

### `recordings` (клас `Recording`)

| Поле | Kotlin | SQLite | Обмеження | Призначення |
|---|---|---|---|---|
| `id` | `Long` | INTEGER | **PK**, автоінкремент | ідентифікатор |
| `performanceId` | `Long` | INTEGER | **FK** → `performances.id`, CASCADE, **UNIQUE** | виконання |
| `filePath` | `String` | TEXT | NOT NULL | шлях до WAV у `filesDir/recordings` |
| `sizeBytes` | `Long` | INTEGER | NOT NULL | розмір файлу |
| `durationMs` | `Long` | INTEGER | NOT NULL | тривалість запису |
| `createdAt` | `Long` | INTEGER | NOT NULL | момент створення |

### `favorite_songs` (клас `FavoriteSong`)

| Поле | Kotlin | SQLite | Обмеження | Призначення |
|---|---|---|---|---|
| `songId` | `Long` | INTEGER | **PK**, **FK** → `songs.id`, CASCADE | пісня |
| `addedAt` | `Long` | INTEGER | NOT NULL | коли додано (для сортування) |

### `sync_outbox` (клас `OutboxEntry`)

| Поле | Kotlin | SQLite | Обмеження | Призначення |
|---|---|---|---|---|
| `id` | `Long` | INTEGER | **PK**, автоінкремент | порядок відправлення |
| `type` | `String` | TEXT | NOT NULL, **UNIQUE** разом із `entityKey` | `favorite` або `performance` |
| `entityKey` | `String` | TEXT | NOT NULL | `slug` пісні або `clientId` виконання |
| `op` | `String` | TEXT | NOT NULL | `upsert` або `delete` |
| `changedAt` | `Long` | INTEGER | NOT NULL | час зміни на пристрої (epoch мс), за ним сервер розв'язує конфлікти |
| `attempts` | `Int` | INTEGER | NOT NULL | скільки разів відправлення не вдалося; після п'яти запис відкидається |

У черзі немає копії даних: для `performance`/`upsert` поля беруться з таблиці `performances` у момент відправлення. Так на сервер піде актуальне значення, а не те, що було на момент зміни.

### DataStore: профіль і налаштування (клас `AppSettings`)

| Ключ | Тип | Типово | Допустимі значення |
|---|---|---|---|
| `nickname` | String | «Співак» | 2–24 символи (порожнє замінюється типовим) |
| `countdown_seconds` | Int | 3 | 0–10 (в інтерфейсі 0, 3, 5) |
| `lyrics_size_sp` | Int | 26 | 18–36 |
| `mic_sensitivity` | Int | 50 | 0–100 |
| `music_volume` | Int | 100 | 0–100 (гучність музики, пам'ятається між запусками) |
| `save_recordings` | Boolean | true | |
| `keep_screen_on` | Boolean | true | |

`AppSettings.sanitized()` приводить значення до меж при кожному читанні й записі, тож пошкоджені дані не потрапляють в інтерфейс.

### DataStore: сесія й синхронізація (клас `SessionState`)

Окремий файл DataStore (`karaoke_session`), щоб налаштування інтерфейсу й службові дані мережі не змішувалися.

| Ключ | Тип | Типово | Призначення |
|---|---|---|---|
| `server_url` | String | `http://10.0.2.2:8080` (`BuildConfig.DEFAULT_SERVER_URL`) | адреса сервера |
| `access_token`, `refresh_token` | String | немає | токени; перед записом шифруються AES-256-GCM ключем Android Keystore |
| `user_id`, `username`, `nickname`, `role` | Long / String | немає | дані користувача, що ввійшов |
| `auto_sync` | Boolean | false | автоматична синхронізація (вмикається після входу) |
| `online_features` | Boolean | true | перемикач онлайн-функцій у налаштуваннях |
| `catalog_since`, `pull_since` | Long | 0 | курсори синхронізації каталогу й змін користувача |
| `last_sync_at`, `last_sync_error` | Long / String | немає | результат останньої синхронізації |

## Класи реалізації

| Роль | Класи |
|---|---|
| Сутності Room | `Song`, `SongReference`, `Performance`, `Recording`, `FavoriteSong`, `OutboxEntry` |
| Моделі результатів запитів | `PerformanceDetails` (`@Embedded` + `@Relation`), `StatsSummary`, `TopSong`, `UserStats`, `PerformanceUpload` |
| DAO | `OutboxDao` (інтерфейс), `SongDao`, `SongReferenceDao`, `FavoriteDao`, `PerformanceDao` (абстрактні класи з транзакціями) |
| База | `KaraokeDatabase` (`@Database`, версія 4, міграції `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, схема експортується в `app/schemas`) |
| Репозиторії | `SongRepository`, `SongReferenceRepository`, `FavoriteRepository`, `PerformanceRepository`, `SettingsRepository`, `AccountRepository`, `OnlineSearchRepository` |
| Сховище сесії | `SessionStore`, `KeystoreTokenProtector` |
| Початкові дані | `DemoData`, `DatabaseSeeder` |

### Основні SQL-запити

| Мета | Запит (скорочено) |
|---|---|
| Каталог | `SELECT * FROM songs ORDER BY id` |
| Пошук | `SELECT * FROM songs WHERE searchKey LIKE '%' \|\| :query \|\| '%'` |
| Обране (пісні) | `SELECT s.* FROM songs s JOIN favorite_songs f ON f.songId = s.id ORDER BY f.addedAt DESC` |
| Додати власну пісню | `INSERT INTO songs` (`SongDao.insert`) після `SongRepository.validate` |
| Видалити власну пісню | `DELETE FROM songs WHERE id = :id`: каскадно видаляє виконання, записи й обране; файли видаляє `SongRepository.deleteUserSong` |
| Перемкнути обране | транзакція: `EXISTS` → `DELETE` або `INSERT` → `INSERT OR REPLACE INTO sync_outbox` для пісень із `slug` (`FavoriteDao.toggle`) |
| Зберегти виконання | транзакція: `INSERT performances` → `INSERT recordings(performanceId)` → запис у `sync_outbox` для виконань каталожних пісень (`saveWithRecording`) |
| Застосувати каталог сервера | транзакція: для кожної пісні `SELECT` за `slug` → `INSERT` або `UPDATE` із тим самим `id`, потім `DELETE` за `slug` (`SongDao.applyCatalog`) |
| Наступна порція черги | `SELECT * FROM sync_outbox WHERE attempts < 5 ORDER BY id LIMIT 200` |
| Історія | `SELECT * FROM performances ORDER BY performedAt DESC` + `@Relation` на пісню й запис |
| Підсумки | `SELECT COUNT(*), COALESCE(SUM(durationMs),0), AVG(score), MAX(score) FROM performances` |
| Топ пісень | `... JOIN songs ... GROUP BY s.id ORDER BY plays DESC, bestScore DESC LIMIT :limit` |
| Останні оцінки | `SELECT score FROM performances WHERE score IS NOT NULL ORDER BY performedAt DESC LIMIT :limit` |

## Шлях даних: від інтерфейсу до БД і назад

**Приклад 1. «Додати в обране».**
1. Користувач натискає сердечко в `SongCard` → `onToggleFavorite`.
2. `CatalogViewModel.toggleFavorite(id)` запускає корутину → `FavoriteRepository.toggle(id)`.
3. Репозиторій викликає `FavoriteDao.toggle` (транзакція `EXISTS` → `INSERT`/`DELETE`).
4. SQLite змінює `favorite_songs`; Room помічає зміну таблиці й **автоматично** перевипускає всі `Flow`, що від неї залежать.
5. `observeIds()` віддає нову множину → `combine` у `CatalogViewModel` → новий `UiState` → екран перемальовує сердечко. Те саме відбувається на вкладці «Обране», якщо вона відкрита.

**Приклад 2. Збереження виконання.** Див. діаграму послідовності «Запис голосу та збереження»: `KaraokeViewModel.savePerformance` → `PerformanceRepository.save` (перевірка) → `PerformanceDao.saveWithRecording` (транзакція) → `performanceId` → подія `Finished` → екран результату підписується на `observeDetails(id)`.

**Приклад 3. Статистика.** `StatsViewModel` підписується на `observeStats()`, що поєднує три запити; після кожного нового виконання БД сама надсилає нові значення, і екран оновлюється без «оновити».

## Початкові демонстраційні дані

- **6 тестових пісень** (`isDemo = true`) у жанрах Поп, Інді, Рок, Балада, Денс, Фолк. Тексти авторські й короткі, аудіо синтезується (`DemoAudioGenerator`).
- **8 демонстраційних виконань** за останні 13 днів з оцінками 55–90 без записів голосу, щоб статистика й історія були наповнені на першому запуску.
- `DatabaseSeeder.seedIfEmpty()` виконується при старті застосунку, але вставляє дані **лише коли `songs` порожня**. Тому повторні запуски нічого не дублюють. Екран не показується, доки наповнення не завершиться (`isReady`).
- У налаштуваннях можна замінити демонстраційну історію (`reloadDemoPerformances()` видаляє лише `isDemo = 1` виконання; власні не чіпає).

## Збереження після повторного запуску

Дані лежать у `/data/data/com.example.karaokestudio/databases/karaoke.db`, налаштування в `files/datastore`, записи в `files/recordings`. Система не очищає їх при закритті застосунку.

Перевірка вручну:
1. Додайте пісню в обране, змініть ім'я в профілі, заспівайте й завершіть виконання.
2. Закрийте застосунок повністю (змахніть з екрана недавніх) і відкрийте знову.
3. Обране, ім'я, історія, статистика й запис на місці; демонстраційні пісні не задублювались.
4. У Android Studio: **View → Tool Windows → App Inspection → Database Inspector** покаже таблиці й рядки. Записи: `adb shell run-as com.example.karaokestudio ls files/recordings`.

Перевірка тестом: `KaraokeDatabaseTest.dataSurvivesReopeningDatabase` створює файлову БД, додає пісню, закриває, відкриває заново й перевіряє наявність рядка.

## Аудіозаписи

`VoiceRecorder` пише WAV (PCM 16 біт, 16 кГц, моно) у `filesDir/recordings/rec_<мітка_часу>.wav`. Розмір близько 1,9 МБ за хвилину; сервер приймає файли до 25 МБ. У БД зберігаються лише шлях, розмір і тривалість.

## Власні пісні та файли

Власна пісня це звичайний рядок `songs` із `isDemo = 0`, `slug = NULL` та `audioSource = file://…`. Пісні із сервера теж мають `isDemo = 0`, але мають `slug` і `audioSource = https://…`, тому їх не можна видалити локально: вони повернулися б із наступною синхронізацією.

1. Користувач обирає файл, `AudioFileManager.importAudio` копіює його в `filesDir/songs/import_<мітка>.<розширення>` (не більше 60 МБ) і визначає тривалість через `MediaMetadataRetriever`. Копія потрібна, щоб пісня працювала після перезапуску без дозволу на чужий файл.
2. Якщо користувач вийшов, не зберігши пісню, скопійований файл видаляється (`AddSongViewModel.onCleared`).
3. Видалення пісні (`deleteUserSong`) видаляє записи голосу, аудіофайл і лише потім рядок у БД. Тестові пісні видаляти не можна.
4. Під час старту `AppContainer.cleanupStorage()` видаляє файли записів і імпортованих пісень, на які не посилається жоден рядок БД (старші за годину), наприклад після аварійного закриття застосунку.

## Обробка помилок і некоректних даних

| Ситуація | Реакція |
|---|---|
| Збій запиту до БД | потік ловить виняток → `UiState.Error` → екран із причиною й кнопкою повтору |
| Виконання з тривалістю ≤ 0 або оцінкою поза 0..100 | `PerformanceRepository.save` відхиляє (`require`) |
| Виконання посилається на неіснуючу пісню | обмеження зовнішнього ключа: `SQLiteConstraintException` (покрито тестом) |
| Пісні чи виконання з таким id немає | екран «не знайдено» замість аварії |
| Порожній/службовий пошуковий запит | `normalizeQuery` прибирає `%` та `_`, порожній запит дає порожній список |
| Некоректні налаштування | `sanitized()` обмежує діапазони |
| Файл запису зник | програвач показує «Файл запису не знайдено на пристрої» |
| Мікрофон недоступний чи дозвіл відхилено | виконання без оцінки, `score = NULL` |
| Власна пісня: порожня назва, понад 60 символів, тривалість ≤ 0 | `SongRepository.validate` відхиляє, у БД нічого не потрапляє (покрито модульними тестами) |
| Імпорт: файл понад 60 МБ або не аудіо | імпорт відхиляється з поясненням, скопійований файл видаляється |
| Збій збереження виконання | тимчасовий файл видаляється, користувач бачить помилку з повтором |
| Пошкоджений DataStore (`IOException`) | читається порожній набір, застосовуються типові значення |

## Тести

| Тип | Файл | Кількість | Що перевіряє |
|---|---|---|---|
| Модульні (JVM) | `LrcParserTest` | 7 | розбір міток, сортування, паузи, рівномірний розподіл, пошук поточного рядка, прогрес усередині рядка |
| Модульні | `ScoreCalculatorTest` | 7 | повна, нульова й часткова оцінка, ігнорування пауз, поріг, зірки |
| Модульні | `SongAndSettingsTest` | 9 | нормалізація пошуку для кирилиці, `searchKey`, межі налаштувань, перевірка власної пісні |
| Модульні | `ServerUrlTest`, `AccountValidatorTest` | 9 | нормалізація адреси сервера, правила імені, пароля й нікнейма |
| Модульні | `MergeRulesTest` | 6 | пріоритет локальних змін, застосування й пропуск віддалених змін |
| Модульні | `SyncManagerTest` | 9 | сторінки каталогу, пакети по 200, статуси `applied`/`stale`/`rejected`, відкладене отримання, помилки |
| Модульні | `PitchTest` | 9 | висота звуку (синуси, голос із гармоніками, тиша) і нотні назви |
| Модульні | `MicCalibrationTest` | 6 | вибір порогу між рівнем шуму й голосу, межі чутливості, відхилення нерозбірливого голосу |
| Модульні (MockWebServer) | `ApiClientTest` | 19 | вхід, оновлення токена, 401, 429, 4xx, 5xx, немає мережі, розбір відповідей, кодування запиту, рейтинг, завантаження запису |
| Інструментальні (Compose UI) | `ComponentsUiTest` | 7 | порожній стан, помилка, картка пісні, кнопки, оцінка, мітка «Тест» |
| Інструментальні (Room) | `KaraokeDatabaseTest` | 9 | пошук кирилицею, обране, транзакція виконання+запису, агрегати, каскад, зовнішній ключ, збереження після перевідкриття, власні пісні й каскадне видалення |
| Інструментальні (Room) | `MigrationTest` | 1 | міграція зі схеми 1 у 2 на реальній БД: дані збережені, `slug` і `clientId` заповнені |
| Інструментальні (Room) | `SyncDaoTest` | 8 | запис у чергу в одній транзакції зі зміною, злиття записів черги, застосування каталогу й змін сервера |

Запуск: `./gradlew testDebugUnitTest` та (з емулятором) `./gradlew connectedDebugAndroidTest`. **У середовищі підготовки проєкту Android-тести не запускались** (там немає Android SDK), тому очікуваний результат ще слід підтвердити першим прогоном. Те, що можна перевірити без SDK, перевірено окремо: SQL міграції виконано на реальній SQLite (`tools/verify/migration_port_test.py`), алгоритм синхронізації відтворено й перевірено в Python (`tools/verify/sync_logic_port_test.py`).

## Відповідність вимогам завдання

| № | Вимога | Де виконано |
|---|---|---|
| 1 | Концептуальна модель | ER-діаграма вище |
| 2 | Зв'язки | таблиця зв'язків вище |
| 3 | Таблиця полів і типів | таблиці полів вище |
| 4 | Первинні та зовнішні ключі | позначені в таблицях полів |
| 5 | Entity-класи | `data/local/entity` |
| 6 | DAO з реальними запитами | `data/local/dao` |
| 7 | RoomDatabase | `data/local/KaraokeDatabase.kt` |
| 8 | Репозиторії | `data/repository` |
| 9 | Дані → ViewModel | `ui/*/*ViewModel.kt`, `ui/AppViewModelProvider.kt` |
| 10 | ViewModel → інтерфейс | `ui/*/*Screen.kt` (`collectAsStateWithLifecycle`) |
| 11 | Пошук пісень | `SongRepository.search`, `SearchViewModel`, `SearchScreen` |
| 12 | Додавання й видалення обраного | `FavoriteDao.toggle`, `FavoriteRepository`, екрани каталогу, обраного, деталей |
| 13 | Збереження історії | `PerformanceDao.saveWithRecording`, `KaraokeViewModel.savePerformance` |
| 14 | Статистика з БД | `observeSummary`, `observeTopSongs`, `observeRecentScores` |
| 15 | Демо-дані | `DemoData`, `DatabaseSeeder` |
| 16 | Збереження після перезапуску | розділ вище та тест `dataSurvivesReopeningDatabase` |
| 17 | Обробка помилок | таблиця вище |
| 18 | Тести | розділ «Тести» |
| 19 | Версіонування схеми й міграція | `MIGRATION_1_2`, `MIGRATION_2_3`, `MigrationTest`, `09-local-database.md` |

## Критерії перевірки

- [ ] Після першого запуску в каталозі 6 пісень із міткою «Тест», в історії 8 демо-виконань. Після оновлення каталогу із сервера пісень стає 10.
- [ ] Пошук «РАНК» знаходить «Ранкова хвиля», запит «%» не повертає весь каталог.
- [ ] Сердечко одразу відображається на всіх екранах.
- [ ] Виконання з мікрофоном з'являється в історії з оцінкою та значком запису, запис відтворюється.
- [ ] Виконання без мікрофона має «—» замість оцінки й не змінює середню.
- [ ] Видалення виконання видаляє файл запису.
- [ ] Після повного перезапуску всі дані на місці й не задубльовані.
