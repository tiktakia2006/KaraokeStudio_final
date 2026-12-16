# Пункт 1. Діаграми мобільного застосунку

Діаграми мають вихідні Mermaid-файли в `docs/diagrams/`, а готові PNG та SVG лежать у відповідних підтеках. Схеми 05 (шар даних) і 07 (ER) оновлено для Room 4 та версійних `SongReference`; їхні PNG/SVG у цьому архіві перемальовані окремо, оскільки `mmdc` у середовищі не встановлено. Статичну узгодженість класів, полів, маршрутів і ER перевіряє `tools/verify/check_consistency.py`. Діаграми 01–14 стосуються мобільного застосунку, діаграми 15–17 описують сервер і розглянуті в `11-server-architecture.md`.

## 1.1. Діаграма компонентів

![Діаграма компонентів Karaoke Studio](diagrams/png/01-component.png)

Вихідний код (`docs/diagrams/01-component.mermaid`):

```mermaid
flowchart TB
    USER(["Користувач"])

    subgraph UI["Інтерфейс: Jetpack Compose"]
        NAV["Навігація<br/>AppNavHost, Screen"]
        SCREENS["Екрани: Home, Catalog, Search, SongDetail, Karaoke,<br/>Result, History, Favorites, Stats, Profile,<br/>Settings, AddSong, Account"]
        LYRICS["Відображення тексту пісні<br/>LyricsPane"]
        DSYS["Дизайн-система<br/>Theme, components, SyncBanner"]
    end

    subgraph VMS["Рівень ViewModel: StateFlow"]
        KVM["KaraokeViewModel<br/>етапи, таймер, збереження"]
        LVM["Home, Catalog, Search,<br/>SongDetail, AddSong ViewModel"]
        HVM["History, Favorites, Stats,<br/>Result ViewModel"]
        PVM["Profile, Settings,<br/>Account ViewModel"]
    end

    subgraph BL["Бізнес-логіка"]
        LRC["LrcParser<br/>синхронізація тексту"]
        SCORE["ScoreCalculator<br/>оцінювання"]
        MERGE["MergeRules<br/>правила злиття змін"]
    end

    subgraph AUDIO["Аудіо"]
        PLAYER["ExoKaraokePlayer, Media3<br/>відтворення, тональність, темп"]
        MIC["VoiceRecorder<br/>мікрофон, запис голосу"]
        FILES["AudioFileManager: імпорт файлів<br/>DemoAudioGenerator"]
    end

    subgraph REPOS["Репозиторії"]
        SREPO["SongRepository<br/>каталог, пошук"]
        FREPO["FavoriteRepository<br/>обране"]
        PREPO["PerformanceRepository<br/>історія, статистика"]
        SETREPO["SettingsRepository<br/>налаштування, профіль"]
        AREPO["AccountRepository<br/>вхід, реєстрація, вихід"]
        OREPO["OnlineSearchRepository<br/>текст, метадані, рейтинг"]
    end

    subgraph NET["Мережа та синхронізація"]
        API["ApiClient, OkHttp<br/>запити, оновлення токена"]
        SESSION["SessionStore<br/>DataStore, токени в Keystore"]
        SYNC["SyncManager<br/>каталог, відправлення, отримання"]
        COORD["SyncCoordinator<br/>тригери синхронізації"]
        WORK["SyncScheduler, SyncWorker<br/>WorkManager"]
        SSTORE["RoomSyncStore<br/>застосування змін у БД"]
        MON["NetworkMonitor<br/>стан мережі"]
    end

    subgraph STORAGE["Сховища даних"]
        DB[("Room, SQLite<br/>таблиці, sync_outbox")]
        STORE[("DataStore<br/>налаштування, сесія")]
        REC[("Файли записів голосу")]
    end

    SERVER["Сервер Karaoke Studio<br/>Node.js, SQLite"]
    EXT["LRCLIB, Apple iTunes Search<br/>через сервер"]

    USER --> UI
    UI <-->|"дії користувача / StateFlow стану"| VMS
    VMS -->|"розбір тексту, оцінювання"| BL
    VMS -->|"відтворення, запис голосу"| AUDIO
    VMS -->|"виклики репозиторіїв"| REPOS
    SREPO --> DB
    FREPO --> DB
    PREPO --> DB
    FREPO -.->|"зміна обраного"| COORD
    PREPO -.->|"нове виконання"| COORD
    SETREPO --> STORE
    AREPO --> API
    OREPO --> API
    AREPO --> SSTORE
    COORD --> WORK
    WORK --> SYNC
    COORD --> SYNC
    SYNC --> API
    SYNC --> SSTORE
    SYNC --> SESSION
    SSTORE --> MERGE
    SSTORE --> DB
    API --> SESSION
    SESSION --> STORE
    VMS -->|"стан мережі"| MON
    MIC --> REC
    PREPO -.->|"видалення файлів"| REC
    API -->|"HTTPS, JSON"| SERVER
    SERVER -->|"тексти, метадані"| EXT
```

### Призначення компонентів

| Компонент | Призначення | Файли |
|---|---|---|
| Екрани | Малюють стан і передають дії користувача у ViewModel | `ui/*/*Screen.kt` |
| Навігація | Маршрути й переходи, нижня панель лише на вкладках | `ui/navigation`, `ui/KaraokeAppRoot.kt` |
| Відображення тексту | Список рядків, підсвітка й прокрутка до поточного рядка | `LyricsPane` у `KaraokeScreen.kt` |
| Дизайн-система | Кольори, типографіка, форми, спільні компоненти | `ui/theme`, `ui/components` |
| ViewModel | Тримають стан екрана у `StateFlow`, виконують дії, не знають про Compose | `ui/*/*ViewModel.kt` |
| `LrcParser` | Перетворює текст із мітками `[mm:ss.xx]` на рядки з часом, знаходить поточний рядок | `domain/lyrics` |
| `ScoreCalculator` | Рахує оцінку з замірів рівня мікрофона | `domain/scoring` |
| `ExoKaraokePlayer` | Відтворення, пауза, перемотування, тональність і темп; прихований за інтерфейсом `KaraokePlayer` | `audio` |
| `VoiceRecorder` | Доступ до мікрофона через `AudioRecord`, запис WAV, вимірювання амплітуди, розпізнавання висоти звуку | `audio` |
| `AudioFileManager`, `DemoAudioGenerator` | Знаходять доріжку пісні, синтезують тестові доріжки, імпортують файли користувача, дають шлях для запису, прибирають зайві файли | `audio` |
| Репозиторії | Єдина точка доступу до даних, перевірка вхідних значень; `AccountRepository` і `OnlineSearchRepository` працюють із сервером | `data/repository`, `data/online` |
| `ApiClient`, `SessionStore` | HTTP-клієнт на OkHttp, повторення запиту після оновлення токена, сховище сесії з токенами, зашифрованими ключем Android Keystore | `data/remote` |
| `SyncManager`, `RoomSyncStore`, `MergeRules` | Послідовна синхронізація: каталог, відправлення черги, отримання змін; застосування змін у БД за правилами злиття | `data/sync` |
| `SyncCoordinator`, `SyncScheduler`, `SyncWorker` | Запуск синхронізації вручну, після змін, під час старту й періодично через WorkManager | `data/sync` |
| `NetworkMonitor` | Показує, чи є мережа, для режиму «Автономно» | `data/network` |
| Room, DataStore, файли | Постійне сховище: реляційні дані, налаштування, аудіофайли | `data/local`, `data/settings` |
| Сервер | REST API власної розробки, через який застосунок отримує каталог, синхронізує дані й шукає тексти та метадані у LRCLIB і Apple iTunes Search | `server/` |

### Рух даних

- **Вгору (стан).** БД → DAO (`Flow`) → репозиторій → ViewModel (`StateFlow<UiState>`) → екран.
- **Вниз (дії).** Екран → метод ViewModel → репозиторій/плеєр/рекордер → БД чи файл.
- **Під час співу.** `KaraokeViewModel` кожні 100 мс питає плеєр про позицію, рекордер про амплітуду й публікує новий стан, за яким екран підсвічує рядок і малює рівень голосу.
- **Файли.** `VoiceRecorder` пише WAV (16 кГц, моно) у `filesDir/recordings`, у БД зберігається лише шлях; видалення виконання видаляє і файл (`PerformanceRepository.delete`).
- **Зміни для сервера.** Зміна обраного чи збереження виконання пише запис у `sync_outbox` у тій самій транзакції, що й сама зміна, і повідомляє `SyncCoordinator`. Той ставить у WorkManager одноразове завдання з затримкою 5 с, а `SyncManager` потім відправляє чергу на сервер.
- **Зміни з сервера.** `SyncManager` отримує каталог і зміни користувача посторінково, `RoomSyncStore` застосовує їх у БД, а `Flow` із DAO самі оновлюють екрани.

## 1.2. Діаграма взаємодії: головний сценарій

Сценарій: користувач шукає пісню, відкриває її, запускає караоке, співає, завершує виконання й зберігає результат.

![Діаграма послідовності: пошук, караоке, збереження](diagrams/png/02-sequence-main-scenario.png)

Вихідний код (`docs/diagrams/02-sequence-main-scenario.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    actor U as Користувач
    participant UI as Compose-екрани
    participant SVM as SearchViewModel
    participant SR as SongRepository
    participant DB as Room, SQLite
    participant KVM as KaraokeViewModel
    participant AF as AudioFileManager
    participant PL as ExoKaraokePlayer
    participant MIC as VoiceRecorder
    participant SC as ScoreCalculator
    participant PR as PerformanceRepository

    U->>UI: вводить частину назви у полі пошуку
    UI->>SVM: onQueryChange(текст)
    SVM->>SVM: debounce 250 мс, нормалізація запиту
    SVM->>SR: search(текст)
    SR->>DB: SELECT з LIKE за searchKey
    DB-->>SR: потік списку пісень
    SR-->>SVM: список пісень
    SVM-->>UI: UiState Success з результатами
    U->>UI: обирає пісню, відкриває деталі, натискає Співати
    UI->>KVM: створення KaraokeViewModel(songId)
    KVM->>SR: get(songId)
    SR->>DB: SELECT за id
    DB-->>SR: Song
    SR-->>KVM: Song
    KVM->>AF: resolveAudio(song)
    AF-->>KVM: URI доріжки
    KVM->>PL: load(uri)
    PL-->>KVM: isReady
    KVM-->>UI: етап READY і текст пісні
    U->>UI: натискає Почати
    UI->>KVM: start(useMic)
    loop відлік 3, 2, 1
        KVM-->>UI: етап COUNTDOWN
    end
    KVM->>MIC: start(файл запису)
    KVM->>PL: play()
    loop кожні 100 мс
        KVM->>PL: currentPositionMs()
        KVM->>MIC: maxAmplitude()
        KVM-->>UI: позиція, поточний рядок, рівень голосу
    end
    alt кінець треку або кнопка Завершити
        KVM->>PL: pause()
        KVM->>MIC: stop()
        MIC-->>KVM: файл запису
        KVM->>SC: calculate(samples, lines, threshold)
        SC-->>KVM: ScoreResult
        KVM->>PR: save(performance, recording)
        PR->>DB: INSERT у performances і recordings в одній транзакції
        DB-->>PR: performanceId
        PR-->>KVM: performanceId
        KVM-->>UI: подія Finished(performanceId)
        UI->>UI: перехід на екран результату
    else вихід через Назад без збереження
        KVM->>MIC: cancel()
        KVM-->>UI: подія Discarded
    end
```

Що показано: кроки 1–8 пошук із затримкою 250 мс; 9–19 відкриття пісні й підготовка плеєра (стан `READY`); 20–27 старт: відлік, запуск доріжки й запису та цикл вимірювань; 28–38 завершення, оцінка й збереження в одній транзакції; 39–40 вихід без збереження.

### Додаткова діаграма: пошук пісні

![Діаграма послідовності: пошук пісні](diagrams/png/03-sequence-search.png)

Вихідний код (`docs/diagrams/03-sequence-search.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    actor U as Користувач
    participant UI as SearchScreen
    participant VM as SearchViewModel
    participant R as SongRepository
    participant D as SongDao
    U->>UI: вводить символи
    UI->>VM: onQueryChange(текст)
    Note over VM: debounce 250 мс, flatMapLatest скасовує попередній запит
    VM->>R: search(текст)
    alt запит порожній після очищення
        R-->>VM: порожній список без звернення до БД
        VM-->>UI: підказка Знайдіть свою пісню
    else є текст
        R->>D: search(запит у нижньому регістрі)
        D-->>R: потік списку Song
        alt знайдено
            R-->>VM: список пісень
            VM-->>UI: картки пісень
        else нічого не знайдено
            R-->>VM: порожній список
            VM-->>UI: порожній стан Нічого не знайдено
        end
    end
    opt помилка бази даних
        D--xR: виняток
        R--xVM: виняток передається у потік
        VM-->>UI: UiState Error і кнопка повтору
    end
```

### Додаткова діаграма: запис голосу та збереження результату

![Діаграма послідовності: запис голосу й збереження](diagrams/png/04-sequence-recording-and-saving.png)

Вихідний код (`docs/diagrams/04-sequence-recording-and-saving.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    participant K as KaraokeViewModel
    participant F as AudioFileManager
    participant M as VoiceRecorder
    participant S as ScoreCalculator
    participant P as PerformanceRepository
    participant DAO as PerformanceDao
    participant DB as Room, SQLite
    K->>F: newRecordingFile()
    F-->>K: файл rec_мітка_часу.wav
    K->>M: start(файл)
    alt мікрофон недоступний
        M-->>K: false
        K->>K: micEnabled = false, виконання без оцінки
    else запис розпочато
        M-->>K: true
    end
    loop кожні 100 мс
        K->>M: maxAmplitude()
        M-->>K: значення від 0 до 32767
        K->>K: додає VoiceSample(позиція, амплітуда)
    end
    K->>M: stop()
    M-->>K: файл або null
    alt тривалість менша за 5 секунд
        K->>M: видалення файлу
        K->>K: подія Discarded
    else достатня тривалість
        K->>S: calculate(samples, lines, threshold)
        S-->>K: ScoreResult або null
        K->>P: save(Performance, Recording)
        P->>P: перевірка: тривалість додатна, оцінка від 0 до 100
        P->>DAO: saveWithRecording
        DAO->>DB: BEGIN
        DAO->>DB: INSERT INTO performances
        DAO->>DB: INSERT INTO recordings з performanceId
        DAO->>DB: COMMIT
        DB-->>P: performanceId
        P-->>K: performanceId
    end
```

### Додаткова діаграма: додавання власної пісні

![Діаграма послідовності: додавання власної пісні](diagrams/png/09-sequence-add-song.png)

Вихідний код (`docs/diagrams/09-sequence-add-song.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    actor U as Користувач
    participant UI as AddSongScreen
    participant VM as AddSongViewModel
    participant AF as AudioFileManager
    participant SR as SongRepository
    participant DB as Room, SQLite
    U->>UI: натискає Обрати файл
    UI->>UI: системний вибір файлу, OpenDocument
    UI->>VM: onAudioPicked(uri)
    VM->>AF: importAudio(uri)
    AF->>AF: копіювання у filesDir/songs з обмеженням 60 МБ
    AF->>AF: визначення тривалості, MediaMetadataRetriever
    alt файл завеликий або не є аудіо
        AF--xVM: виняток з поясненням
        VM-->>UI: повідомлення про помилку
    else файл прийнято
        AF-->>VM: ImportedAudio, файл, назва, тривалість
        VM-->>UI: назва файлу й тривалість, назва пісні з імені файлу
    end
    U->>UI: вводить текст пісні, вставка або файл .lrc
    UI->>VM: onLyricsChange(текст)
    U->>UI: натискає Зберегти пісню
    UI->>VM: save()
    VM->>SR: add(Song)
    SR->>SR: validate(song)
    alt дані некоректні
        SR--xVM: IllegalArgumentException
        VM-->>UI: повідомлення про помилку
    else дані коректні
        SR->>DB: INSERT INTO songs
        DB-->>SR: songId
        SR-->>VM: songId
        VM-->>UI: подія Saved(songId)
        UI->>UI: перехід на екран деталей пісні
    end
```

### Додаткова діаграма: вхід в обліковий запис

![Діаграма послідовності: вхід](diagrams/png/11-sequence-sign-in.png)

Вихідний код (`docs/diagrams/11-sequence-sign-in.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    actor U as Користувач
    participant UI as AccountScreen
    participant VM as AccountViewModel
    participant R as AccountRepository
    participant A as ApiClient
    participant S as Сервер
    participant T as SessionStore
    participant Q as RoomSyncStore
    participant C as SyncCoordinator
    U->>UI: ім'я, пароль, Увійти
    UI->>VM: submit()
    VM->>VM: AccountValidator перевіряє поля
    alt поля некоректні
        VM-->>UI: повідомлення про помилку біля форми
    else поля коректні
        VM->>R: signIn(ім'я, пароль)
        R->>A: login(ім'я, пароль)
        A->>S: POST /api/v1/auth/login
        alt невірні дані
            S-->>A: 401, Невірне ім'я користувача або пароль
            A--xVM: Unauthorized
            VM-->>UI: текст помилки
        else забагато спроб
            S-->>A: 423, обліковий запис заблоковано
            A--xVM: Client(423, account_locked)
            VM-->>UI: Забагато невдалих спроб входу
        else успіх
            S-->>A: 200, токен, токен оновлення, користувач
            A->>T: saveSession(шифрування в Keystore)
            A-->>R: SessionDto
            R->>Q: enqueueAllLocal()
            Note over Q: у чергу потрапляють обране й виконання до каталожних пісень, демо-історія пропускається
            R->>C: setAutoSync(true)
            C->>C: schedulePeriodic, requestSoon
            R->>C: syncNow()
            R-->>VM: SessionDto
            VM-->>UI: Вітаємо, синхронізацію запущено
        end
    end
    opt немає мережі
        A--xVM: NoNetwork
        VM-->>UI: Немає з'єднання з сервером
    end
```

Дані спочатку перевіряє `AccountValidator`, щоб не ходити на сервер із явно некоректними значеннями. Після успішного входу токени шифруються ключем Android Keystore й зберігаються в DataStore. Усе локальне обране та історія до каталожних пісень ставляться у чергу відправлення, тому дані, накопичені до реєстрації, не втрачаються. Демонстраційна історія в чергу не потрапляє, щоб не псувати рейтинг.

### Додаткова діаграма: синхронізація

![Діаграма послідовності: синхронізація](diagrams/png/12-sequence-sync.png)

Вихідний код (`docs/diagrams/12-sequence-sync.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    participant T as Тригер: кнопка, WorkManager
    participant M as SyncManager
    participant A as ApiClient
    participant S as Сервер
    participant Q as RoomSyncStore
    participant D as Room
    participant K as SessionStore
    T->>M: sync()
    Note over M: Mutex: одночасно виконується лише одна синхронізація
    loop сторінки каталогу, поки hasMore
        M->>A: fetchSongs(since, 200)
        A->>S: GET /api/v1/songs?since=N&limit=200
        S-->>A: items, hasMore, nextSince
        M->>Q: applyCatalog(оновлені, видалені)
        Q->>D: транзакція: upsert за slug, видалення за slug
        M->>K: setCatalogSince(nextSince)
    end
    alt користувач не ввійшов
        M-->>T: SyncReport тільки з каталогом
    else користувач ввійшов
        loop пакети до 200 змін, поки черга не порожня
            M->>Q: nextBatch(200)
            Q->>D: читання sync_outbox
            Q-->>M: PendingChange
            M->>A: push(зміни)
            A->>S: POST /api/v1/sync/push
            S-->>A: results: applied, stale, rejected
            M->>Q: settle(вирішені записи)
            opt відповідь не охопила запис або timestamp_in_future
                M->>Q: markAttempt(записи)
                Note over M: цикл зупиняється, отримання змін відкладається
            end
        end
        alt у черзі лишились власні зміни
            M-->>T: SyncReport(pullDeferred = true)
        else черга порожня
            loop сторінки змін користувача, поки hasMore
                M->>A: pull(since)
                A->>S: GET /api/v1/sync/pull?since=N
                S-->>A: changes, hasMore, nextSince
                M->>Q: applyUserChanges(зміни)
                Q->>D: MergeRules.decide для кожної зміни, застосування в одній транзакції
                M->>K: setPullSince(nextSince)
            end
            M-->>T: SyncReport(відправлено, отримано)
        end
    end
    opt помилка мережі, 5xx або 429
        A--xM: ApiException
        M->>K: recordResult(час, текст помилки)
        M--xT: виняток, WorkManager повторить із затримкою
    end
```

Порядок кроків важливий. Спочатку завжди оновлюється каталог, бо зміни обраного й виконань посилаються на пісні за `slug`. Потім відправляється власна черга. Зміни з сервера отримуються тільки тоді, коли черга порожня, тож чужа версія ніколи не затре невідправлену локальну. Для окремої сутності з відкладеною зміною пропуск діє й під час отримання (`MergeRules.decide`).

### Додаткова діаграма: оновлення токена

![Діаграма послідовності: оновлення токена](diagrams/png/14-sequence-token-refresh.png)

Вихідний код (`docs/diagrams/14-sequence-token-refresh.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    participant C as Виклик API
    participant A as ApiClient
    participant L as Mutex оновлення
    participant K as SessionStore
    participant S as Сервер
    C->>A: запит із токеном доступу
    A->>S: GET /api/v1/sync/pull
    S-->>A: 401, токен прострочений
    alt токена оновлення немає
        A--xC: Unauthorized
    else токен оновлення є
        A->>L: захоплення блокування
        A->>K: accessToken()
        alt інший виклик уже оновив токен
            K-->>A: новий токен
        else токен той самий
            A->>S: POST /api/v1/auth/refresh
            alt сервер прийняв
                S-->>A: нова пара токенів, старий токен оновлення анульовано
                A->>K: saveSession(нова пара)
            else токен оновлення недійсний
                S-->>A: 401
                A->>K: clearSession()
                A--xC: Unauthorized, Сесію завершено
            end
        end
        A->>S: повторний запит із новим токеном
        S-->>A: 200
        A-->>C: результат
    end
    Note over S: якщо анульований токен оновлення з'явиться знову, сервер скасовує всю гілку сесій
```

Токен доступу живе годину, токен оновлення місяць. Користувач цього не помічає: після відповіді 401 `ApiClient` один раз оновлює сесію й повторює запит. Блокування `Mutex` не дає двом паралельним запитам оновити токен одночасно: другий бачить уже новий токен і просто повторює запит.

### Додаткова діаграма: пошук тексту онлайн

![Діаграма послідовності: пошук тексту онлайн](diagrams/png/13-sequence-online-lyrics.png)

Вихідний код (`docs/diagrams/13-sequence-online-lyrics.mermaid`):

```mermaid
sequenceDiagram
    autonumber
    actor U as Користувач
    participant UI as AddSongScreen
    participant VM as AddSongViewModel
    participant R as OnlineSearchRepository
    participant A as ApiClient
    participant S as Сервер
    participant X as LRCLIB
    U->>UI: Знайти текст онлайн
    UI->>VM: findLyrics()
    alt немає назви
        VM-->>UI: Спочатку введіть назву пісні
    else онлайн-функції вимкнені або немає входу
        Note over UI: кнопки неактивні, показано підказку
    else можна шукати
        VM-->>UI: індикатор Шукаємо текст
        VM->>R: findLyrics(назва, виконавець, тривалість)
        R->>A: lyrics(назва, виконавець, секунди)
        A->>S: GET /api/v1/integrations/lyrics
        alt відповідь є в кеші сервера
            S-->>A: found, cached = true
        else кешу немає
            S->>X: GET /api/get з User-Agent застосунку
            alt текст знайдено
                X-->>S: syncedLyrics, plainLyrics
                S-->>A: found, lyrics, attribution
            else не знайдено
                X-->>S: 404
                S-->>A: found = false
            end
        end
        alt текст знайдено
            A-->>VM: LyricsOffer з джерелом
            VM-->>UI: діалог із прикладом рядків і підписом Джерело
            alt користувач натиснув Використати
                UI->>VM: acceptLyrics()
                VM-->>UI: поле тексту заповнено
            else Скасувати
                UI->>VM: dismissLyrics()
            end
        else не знайдено
            VM-->>UI: Текст для цієї пісні не знайдено
        end
    end
    opt помилка
        S--xA: 429 або 502, або немає мережі
        A--xVM: ApiException
        VM-->>UI: зрозуміле повідомлення з причиною
    end
```

Застосунок не звертається до LRCLIB напряму: запит іде через власний сервер, який кешує відповіді, обмежує частоту й підписує застосунок в `User-Agent`. Знайдений текст не підставляється мовчки: користувач бачить приклад рядків і джерело та сам вирішує, чи замінити поточний текст.

### Приклади роботи системи

| Ситуація | Що відбувається |
|---|---|
| Запит «РАНК» | `normalizeQuery` дає «ранк», БД шукає у `searchKey` («ранкова хвиля demo band»), знаходить «Ранкова хвиля» |
| Запит «%» | після очищення порожній, повертається підказка, а не весь каталог |
| Дозвіл на мікрофон відхилено | перемикач мікрофона вимикається, виконання йде без запису, на екрані результату «Виконання без оцінки» |
| Закрили екран на 3-й секунді | виконання коротше за 5 с, `Discarded`, файл запису видаляється, у БД нічого не потрапляє |
| Файл на 80 МБ або не аудіо | `importAudio` відхиляє його з поясненням і видаляє скопійований файл, пісня не додається |
| Збій запису в БД | `KaraokeViewModel` ловить виняток, видаляє файл і показує помилку з кнопкою повтору |
| Відмітили пісню обраною без мережі | зміна одразу в БД, запис у `sync_outbox`, завдання WorkManager чекає на мережу й відправить зміну пізніше |
| Обране змінили на двох пристроях | сервер порівнює час клієнта: пізніша зміна перемагає, застаріла отримує статус `stale`, а `pull` приносить актуальне значення |
| Токен доступу прострочився під час синхронізації | `ApiClient` оновлює сесію й повторює запит, користувач нічого не помічає |
| Токен оновлення відкликано | `clearSession`, статус «Сесію завершено, увійдіть знову», дані на пристрої лишаються |
| Сервер відповів 429 | `ApiException.RateLimited` із `Retry-After`, WorkManager повторить пізніше, у діалозі пошуку тексту видно, через скільки секунд спробувати |
| Немає мережі в каталозі | показано збережений каталог і позначку «Автономний режим» |

## 1.3. Діаграми класів

### Шар даних

![Діаграма класів: сутності, DAO, база, репозиторії](diagrams/png/05-class-data-layer.png)

Вихідний код (`docs/diagrams/05-class-data-layer.mermaid`):

```mermaid
classDiagram
    direction LR

    class Song {
        +Long id
        +String title
        +String artist
        +Long durationMs
        +String lyrics
        +String audioSource
        +String coverSource
        +String genre
        +Boolean isDemo
        +String searchKey
        +String slug
        +Long remoteUpdatedAt
        +String melody
        +Long lyricsOffsetMs
    }
    class Performance {
        +Long id
        +Long songId
        +Long performedAt
        +Long durationMs
        +Int score
        +Boolean isDemo
        +String clientId
        +Float pitchAccuracy
        +Float voiceShare
        +Float lineMatch
        +Float rhythmAccuracy
        +Float toneSteadiness
        +Float pitchCoverage
        +Float wordMatch
        +String scoreMode
        +Int scoringVersion
        +Long timingShiftMs
        +Float pitchConfidence
        +String noteBreakdown
        +Long referenceId
        +Int referenceVersion
    }
    class SongReference {
        +Long id
        +Long songId
        +Int version
        +String melodyData
        +String source
        +String status
        +Float confidence
        +String authorName
        +Long createdAt
        +Long approvedAt
    }
    class Recording {
        +Long id
        +Long performanceId
        +String filePath
        +Long sizeBytes
        +Long durationMs
        +Long createdAt
    }
    class FavoriteSong {
        +Long songId
        +Long addedAt
    }
    class OutboxEntry {
        +Long id
        +String type
        +String entityKey
        +String op
        +Long changedAt
        +Int attempts
    }
    class PerformanceDetails {
        +Performance performance
        +Song song
        +Recording recording
    }
    class StatsSummary {
        +Int totalCount
        +Long totalDurationMs
        +Double averageScore
        +Int bestScore
    }
    class TopSong {
        +Long songId
        +String title
        +Int plays
        +Int bestScore
    }

    class SongDao {
        <<abstract>>
        +observeAll() Flow~List~Song~~
        +observeById(id Long) Flow~Song~
        +getById(id Long) Song
        +search(query String) Flow~List~Song~~
        +count() Int
        +insertAll(songs List~Song~) List~Long~
        +insert(song Song) Long
        +deleteById(id Long)
        +getBySlug(slug String) Song
        +idBySlug(slug String) Long
        +update(song Song)
        +applyCatalog(upserts List~Song~, deletedSlugs List~String~)
    }
    class FavoriteDao {
        <<abstract>>
        +insert(favorite FavoriteSong)
        +delete(songId Long)
        +observeIds() Flow~List~Long~~
        +observeSongs() Flow~List~Song~~
        +toggle(songId Long) Boolean
        +setFavorite(songId Long, favorite Boolean)
        +clearAll()
    }
    class SongReferenceDao {
        <<abstract>>
        +createDraft(songId Long, melodyData String, confidence Float, authorName String, source String) Long
        +updateDraft(id Long, melodyData String, confidence Float)
        +approveDraft(id Long) SongReference
        +approvedForSong(songId Long) SongReference
        +observeForSong(songId Long) Flow~List~SongReference~~
        +deleteUnapproved(id Long)
    }
    class PerformanceDao {
        <<abstract>>
        +saveWithRecording(performance Performance, recording Recording) Long
        +observeHistory() Flow~List~PerformanceDetails~~
        +observeDetails(id Long) Flow~PerformanceDetails~
        +observeBySong(songId Long) Flow~List~Performance~~
        +observeSummary() Flow~StatsSummary~
        +observeTopSongs(limit Int) Flow~List~TopSong~~
        +getRecordingPathsForSong(songId Long) List~String~
        +deleteById(id Long)
        +deleteTracked(id Long)
        +clearAllTracked()
        +getByClientId(clientId String) Performance
    }
    class OutboxDao {
        <<interface>>
        +upsert(entry OutboxEntry)
        +next(limit Int, maxAttempts Int) List~OutboxEntry~
        +delete(ids List~Long~)
        +markAttempt(ids List~Long~)
        +count() Int
        +observeCount() Flow~Int~
        +pendingKeys() List~String~
        +enqueueAllFavorites()
        +enqueueAllPerformances()
    }
    class KaraokeDatabase {
        <<abstract>>
        +songDao() SongDao
        +favoriteDao() FavoriteDao
        +performanceDao() PerformanceDao
        +songReferenceDao() SongReferenceDao
        +outboxDao() OutboxDao
    }

    class SongRepository {
        +observeAll() Flow~List~Song~~
        +search(rawQuery String) Flow~List~Song~~
        +get(id Long) Song
        +add(song Song) Long
        +deleteUserSong(song Song)
        +validate(song Song) String
        +normalizeQuery(raw String) String
    }
    class FavoriteRepository {
        +observeIds() Flow~Set~Long~~
        +observeSongs() Flow~List~Song~~
        +toggle(songId Long) Boolean
        +add(songId Long)
        +remove(songId Long)
        +clear()
    }
    class SongReferenceRepository {
        +observeForSong(songId Long) Flow~List~SongReference~~
        +approvedForSong(songId Long) SongReference
        +saveDraft(songId Long, melodyData String, confidence Float, authorName String, source String) Long
        +approveDraft(id Long) SongReference
        +deleteDraft(id Long)
    }
    class PerformanceRepository {
        +observeHistory() Flow~List~PerformanceDetails~~
        +observeStats() Flow~UserStats~
        +save(performance Performance, recording Recording) Long
        +delete(performanceId Long)
        +clearHistory()
    }

    Song "1" --> "0..*" Performance : виконується
    Song "1" --> "0..*" SongReference : має версії еталона
    SongReference "1" --> "0..*" Performance : логічна версія в результаті
    Song "1" --> "0..1" FavoriteSong : в обраному
    Performance "1" --> "0..1" Recording : має запис
    PerformanceDetails ..> Performance
    PerformanceDetails ..> Song
    PerformanceDetails ..> Recording
    KaraokeDatabase --> SongDao
    KaraokeDatabase --> FavoriteDao
    KaraokeDatabase --> PerformanceDao
    KaraokeDatabase --> SongReferenceDao
    KaraokeDatabase --> OutboxDao
    OutboxDao ..> OutboxEntry
    FavoriteDao ..> OutboxEntry
    PerformanceDao ..> OutboxEntry
    SongRepository --> SongDao
    SongRepository --> PerformanceDao
    SongReferenceRepository --> SongReferenceDao
    FavoriteRepository --> FavoriteDao
    PerformanceRepository --> PerformanceDao
    PerformanceDao ..> StatsSummary
    PerformanceDao ..> TopSong
```

### Логіка караоке, аудіо та ViewModel

![Діаграма класів: караоке, аудіо, оцінювання](diagrams/png/06-class-karaoke-logic.png)

Вихідний код (`docs/diagrams/06-class-karaoke-logic.mermaid`):

```mermaid
classDiagram
    direction TB

    class KaraokeViewModel {
        -Long songId
        -List~VoiceSample~ samples
        +StateFlow~KaraokeUiState~ state
        +Flow~KaraokeEvent~ events
        +start(useMic Boolean)
        +togglePause()
        +restart()
        +finish()
        +discard()
        +changeSemitones(delta Int)
        +changeSpeed(speed Float)
        +setVolume(percent Int)
        +saveVolume(percent Int)
        +pauseIfSinging()
        +reload()
    }
    class KaraokeUiState {
        +KaraokePhase phase
        +Song song
        +List~LyricLine~ lines
        +Int currentLine
        +Long positionMs
        +Int semitones
        +Float speed
        +Int volume
        +Boolean micEnabled
        +Float level
    }
    class KaraokePhase {
        <<enumeration>>
        LOADING
        READY
        COUNTDOWN
        SINGING
        PAUSED
        SAVING
        ERROR
    }
    class KaraokeEvent {
        <<interface>>
    }
    class Finished {
        +Long performanceId
    }
    class Discarded {
        +String reason
    }

    class KaraokePlayer {
        <<interface>>
        +StateFlow~PlayerState~ state
        +load(uri Uri)
        +play()
        +pause()
        +seekTo(positionMs Long)
        +currentPositionMs() Long
        +setTranspose(semitones Int)
        +setSpeed(speed Float)
        +setVolume(volume Float)
        +release()
    }
    class ExoKaraokePlayer
    class PlayerState {
        +Boolean isReady
        +Boolean isPlaying
        +Boolean ended
        +Long durationMs
        +String error
    }
    class VoiceRecorder {
        +start(file File) Boolean
        +maxAmplitude() Int
        +pause()
        +resume()
        +stop() File
        +cancel()
    }
    class AudioFileManager {
        +newRecordingFile() File
        +resolveAudio(song Song) Uri
        +importAudio(uri Uri) ImportedAudio
        +readText(uri Uri) String
        +cleanupOrphans(recordingPaths Collection, userSongSources Collection)
    }
    class ImportedAudio {
        +File file
        +String displayName
        +Long durationMs
    }
    class AddSongViewModel {
        +StateFlow~AddSongUiState~ state
        +onAudioPicked(uri Uri)
        +onLyricsFilePicked(uri Uri)
        +save()
    }
    class DemoAudioGenerator {
        <<object>>
        +render(preset DemoPreset, target File)
    }

    class LrcParser {
        <<object>>
        +parse(raw String, durationMs Long) List~LyricLine~
        +indexAt(lines List~LyricLine~, positionMs Long) Int
        +progressAt(lines List~LyricLine~, index Int, positionMs Long) Float
    }
    class LyricLine {
        +Long timeMs
        +String text
    }
    class ScoreCalculator {
        <<object>>
        +thresholdFor(sensitivity Int) Int
        +calculate(samples List~VoiceSample~, lines List~LyricLine~, threshold Int) ScoreResult
        +starsFor(score Int) Int
    }
    class VoiceSample {
        +Long timeMs
        +Int amplitude
    }
    class ScoreResult {
        +Int score
        +Int stars
        +Float activeShare
    }

    class SettingsRepository {
        +Flow~AppSettings~ settings
        +update(transform Function)
    }
    class AppSettings {
        +String nickname
        +Int countdownSeconds
        +Int lyricsSizeSp
        +Int micSensitivity
        +Int musicVolume
        +Boolean saveRecordings
        +Boolean keepScreenOn
    }
    class AppContainer {
        +createPlayer() KaraokePlayer
        +createRecorder() VoiceRecorder
    }
    class AppViewModelProvider {
        +Factory
    }

    KaraokeViewModel --> KaraokeUiState : публікує
    KaraokeViewModel ..> KaraokeEvent : надсилає
    KaraokeUiState --> KaraokePhase
    KaraokeEvent <|.. Finished
    KaraokeEvent <|.. Discarded
    KaraokeViewModel --> KaraokePlayer
    KaraokePlayer <|.. ExoKaraokePlayer
    ExoKaraokePlayer --> PlayerState
    KaraokeViewModel --> VoiceRecorder
    KaraokeViewModel --> AudioFileManager
    AudioFileManager ..> DemoAudioGenerator
    AudioFileManager ..> ImportedAudio
    AddSongViewModel --> AudioFileManager
    AddSongViewModel --> SongRepository
    KaraokeViewModel ..> LrcParser
    LrcParser ..> LyricLine
    KaraokeViewModel ..> ScoreCalculator
    ScoreCalculator ..> VoiceSample
    ScoreCalculator ..> ScoreResult
    KaraokeViewModel --> SongRepository
    KaraokeViewModel --> PerformanceRepository
    KaraokeViewModel --> SettingsRepository
    SettingsRepository ..> AppSettings
    AppContainer --> SongRepository
    AppContainer --> PerformanceRepository
    AppContainer --> SettingsRepository
    AppViewModelProvider ..> AppContainer
    AppViewModelProvider ..> KaraokeViewModel : створює
```

Діаграма містить тільки класи, які є в коді. Інші ViewModel (`Home`, `Catalog`, `Search`, `SongDetail`, `History`, `Favorites`, `Stats`, `Result`, `Profile`, `Settings`, `Account`) мають однаковий вигляд: `StateFlow<UiState<...>>` плюс методи дій, тому на діаграму не винесені.

### Мережевий шар і синхронізація

![Діаграма класів: мережа й синхронізація](diagrams/png/10-class-network-sync.png)

Вихідний код (`docs/diagrams/10-class-network-sync.mermaid`):

```mermaid
classDiagram
    direction LR

    class RemoteApi {
        <<interface>>
        +fetchSongs(since Long, limit Int) SongPageDto
        +push(changes List~ChangeDto~) PushResponse
        +pull(since Long) PullResponse
    }
    class ApiClient {
        +register(username String, password String, nickname String) SessionDto
        +login(username String, password String) SessionDto
        +logout()
        +me() UserDto
        +updateNickname(nickname String) UserDto
        +changePassword(current String, new String) SessionDto
        +deleteAccount(password String)
        +leaderboard(slug String, limit Int) LeaderboardDto
        +lyrics(title String, artist String, durationSec Int) LyricsDto
        +metadata(query String, limit Int) MetadataDto
        +uploadRecording(clientId String, file File) RecordingDto
        +deleteRecording(clientId String)
    }
    class ApiException {
        <<sealed>>
        +Boolean isRetryable
    }
    class TokenStore {
        <<interface>>
        +serverUrl() String
        +accessToken() String
        +refreshToken() String
        +saveSession(session SessionDto)
        +clearSession()
    }
    class TokenProtector {
        <<interface>>
        +protect(plain String) String
        +unprotect(stored String) String
    }
    class KeystoreTokenProtector
    class SessionState {
        +String serverUrl
        +Boolean signedIn
        +Boolean autoSync
        +Boolean onlineFeatures
        +Long catalogSince
        +Long pullSince
        +Long lastSyncAt
    }
    class SessionStore {
        +current() SessionState
        +setServerUrl(url String)
        +setAutoSync(enabled Boolean)
        +setOnlineFeatures(enabled Boolean)
        +setNickname(nickname String)
    }
    class SyncCursors {
        <<interface>>
        +isSignedIn() Boolean
        +catalogSince() Long
        +setCatalogSince(value Long)
        +pullSince() Long
        +setPullSince(value Long)
        +recordResult(at Long, error String)
    }
    class SyncStore {
        <<interface>>
        +nextBatch(limit Int) List~PendingChange~
        +settle(entryIds List~Long~)
        +markAttempt(entryIds List~Long~)
        +hasPending() Boolean
        +applyCatalog(upserts List~SongDto~, deletedSlugs List~String~)
        +applyUserChanges(changes List~PullChangeDto~) Int
        +enqueueAllLocal()
        +clearOutbox()
        +observePending() Flow~Int~
    }
    class RoomSyncStore
    class MergeRules {
        +keyOf(change PullChangeDto) String
        +decide(change PullChangeDto, pendingKeys Set~String~, existsLocally Boolean, sameAsLocal Boolean) MergeAction
    }
    class SyncManager {
        +sync() SyncReport
        +StateFlow status
    }
    class SyncStatus {
        <<sealed>>
    }
    class SyncReport {
        +Int catalogUpdated
        +Int pushed
        +Int stale
        +Int rejected
        +Int pulled
        +Boolean pullDeferred
    }
    class PendingChange {
        +Long entryId
        +ChangeDto change
    }
    class SyncTrigger {
        <<interface>>
        +onLocalChange()
    }
    class SyncCoordinator {
        +onLocalChange()
        +syncNow()
        +onAppStart()
        +setAutoSync(enabled Boolean)
    }
    class SyncScheduler {
        +schedulePeriodic()
        +requestSoon(delaySeconds Long)
        +cancelAll()
    }
    class SyncWorker {
        +doWork() Result
    }
    class NetworkMonitor {
        +isOnlineNow() Boolean
    }
    class AccountRepository {
        +signIn(username String, password String) SessionDto
        +register(username String, password String, nickname String) SessionDto
        +signOut()
        +changePassword(current String, new String)
        +deleteAccount(password String)
        +updateNickname(nickname String)
        +pushNicknameIfSignedIn(nickname String)
        +saveServerUrl(url String)
        +setOnlineFeatures(enabled Boolean)
        +observePending() Flow~Int~
    }
    class OnlineSearchRepository {
        +findLyrics(title String, artist String, durationMs Long) LyricsOffer
        +suggestMetadata(query String) MetadataResult
        +leaderboard(slug String) LeaderboardDto
    }
    class AccountValidator {
        +username(raw String) String
        +password(raw String) String
        +nickname(raw String) String
    }
    class ServerUrl {
        +normalize(raw String) String
        +isSecure(url String) Boolean
    }

    ApiClient ..|> RemoteApi
    ApiClient --> TokenStore
    ApiClient ..> ApiException
    SessionStore ..|> TokenStore
    SessionStore ..|> SyncCursors
    SessionStore --> TokenProtector
    SessionStore ..> SessionState
    KeystoreTokenProtector ..|> TokenProtector
    RoomSyncStore ..|> SyncStore
    RoomSyncStore --> MergeRules
    SyncManager --> RemoteApi
    SyncManager --> SyncStore
    SyncManager --> SyncCursors
    SyncManager ..> SyncStatus
    SyncManager ..> SyncReport
    SyncStore ..> PendingChange
    SyncCoordinator ..|> SyncTrigger
    SyncCoordinator --> SyncManager
    SyncCoordinator --> SyncScheduler
    SyncCoordinator --> SessionStore
    SyncScheduler --> SyncWorker
    SyncWorker --> SyncManager
    AccountRepository --> ApiClient
    AccountRepository --> SessionStore
    AccountRepository --> SyncStore
    AccountRepository --> SyncCoordinator
    OnlineSearchRepository --> ApiClient
```

`SyncManager` залежить від інтерфейсів `RemoteApi`, `SyncStore` і `SyncCursors`, а не від OkHttp, Room чи DataStore. Завдяки цьому його алгоритм перевіряється звичайними модульними тестами з підставними реалізаціями (`SyncManagerTest`). Реальні реалізації: `ApiClient`, `RoomSyncStore`, `SessionStore`.

## 1.4. Діаграми потоку: обробка голосу і запиту на сервері

Перша діаграма показує, як звук із мікрофона стає нотою на екрані й оцінкою: окремі гілки для запису у файл, визначення висоти (фільтр, YIN, згладжування) і рішення, чи вважати звук голосом (підлога шуму, рівень фонограми, шлюз). Докладний опис: `13-pitch-scoring.md`.

![Обробка голосу: від мікрофона до оцінки](diagrams/png/18-flow-voice-pipeline.png)

Друга діаграма показує десять етапів конвеєра обробки запиту на сервері й помилки, які кожен з них може повернути. Докладний опис: `14-request-processing.md`.

![Етапи конвеєра обробки запиту](diagrams/png/19-flow-request-pipeline.png)

Вихідний код обох діаграм лежить у `docs/diagrams/18-flow-voice-pipeline.mermaid` і `docs/diagrams/19-flow-request-pipeline.mermaid`, а зображення створює `tools/diagrams/draw_flow_diagrams.py`.

## Узгодження діаграм із кодом

| Діаграма | Де в коді |
|---|---|
| Компоненти | пакети `ui`, `domain`, `audio`, `data`, `di` |
| Послідовність, головний сценарій | `SearchViewModel.results`, `KaraokeViewModel.load/start/startTicker/finish/savePerformance` |
| Послідовність, пошук | `SearchViewModel`, `SongRepository.search`, `SongDao.search` |
| Послідовність, власна пісня | `AddSongViewModel`, `AudioFileManager.importAudio`, `SongRepository.add` |
| Послідовність, запис і збереження | `KaraokeViewModel.savePerformance`, `PerformanceRepository.save`, `PerformanceDao.saveWithRecording` |
| Клас, дані | `data/local/entity`, `data/local/dao`, `data/local/model`, `data/repository` |
| Клас, караоке | `ui/karaoke/KaraokeViewModel.kt`, `audio`, `domain` |
| Клас, мережа й синхронізація | `data/remote`, `data/sync`, `data/online`, `data/network` |
| Послідовність, вхід | `AccountViewModel.submit`, `AccountRepository.signIn`, `ApiClient.login`, `RoomSyncStore.enqueueAllLocal` |
| Послідовність, синхронізація | `SyncManager.sync`, `RoomSyncStore`, `SessionStore` |
| Послідовність, оновлення токена | `ApiClient.execute`, `renewAccessToken` |
| Послідовність, пошук тексту | `AddSongViewModel.findLyrics`, `OnlineSearchRepository.findLyrics` |

## Як отримати зображення діаграм

1. **Онлайн.** Відкрити <https://mermaid.live>, вставити вміст `.mermaid` файлу, експортувати PNG або SVG.
2. **Командний рядок** (потрібен Node.js):
   ```
   npm install -g @mermaid-js/mermaid-cli
   mmdc -c docs/diagrams/mermaid-config.json -i docs/diagrams/01-component.mermaid -o 01-component.png -b white -s 2
   ```
   Прапорець `-s 2` подвоює роздільну здатність, що важливо для друку у звіті. Файл `mermaid-config.json` дає ті самі кольори, що й готові зображення.
3. **VS Code.** Розширення «Markdown Preview Mermaid Support» показує діаграми в `.md`, а «Mermaid Editor» експортує зображення.
4. **GitHub.** Блоки ```` ```mermaid ```` у `.md` малюються автоматично.
5. **У Word.** Вставити PNG із `docs/diagrams/png` (Вставлення → Рисунок) і підписати «Рисунок N — …».
