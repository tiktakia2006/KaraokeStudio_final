# Перша збірка та перевірка Karaoke Studio 2.3.0

Це інструкція саме для поточної конфігурації репозиторію. Публікація в Google Play не є метою курсової. Не погоджуйтеся на довільні автоматичні оновлення AGP або Gradle: спершу перевіряйте сумісність версій у `gradle/libs.versions.toml`.

## Вимоги середовища

- Android Studio з Android SDK Platform 35 і відповідними Build Tools.
- JDK 17 для Gradle.
- Kotlin 2.0.21, Android Gradle Plugin 8.7.3, Gradle Wrapper 8.9 і KSP 2.0.21-1.0.28 (версії зафіксовані в проєкті).
- Для Android instrumentation tests потрібен емулятор або фізичний пристрій із підтримуваною версією Android.
- Для серверної частини потрібен Node.js 22.5 або новіший.

## Відкриття й синхронізація

1. Розпакуйте `KaraokeStudio_project.zip` у звичайну теку, шлях якої не містить спеціальних символів.
2. В Android Studio виберіть **File → Open** і відкрийте кореневу теку, де розміщені `settings.gradle.kts`, `gradlew.bat` та `app/`.
3. У **Settings → Build Tools → Gradle** виберіть JDK 17 і Gradle Wrapper.
4. Дочекайтеся завершення Gradle Sync. Не створюйте `local.properties` вручну, якщо Android Studio вже знайшла SDK; якщо не знайшла, вкажіть локальний шлях до встановленого SDK.
5. Не додавайте Android SDK, `local.properties`, секрети або файли ключів підпису до Git.

## Збірка й перевірки

У Windows PowerShell із кореня проєкту:

```powershell
.\gradlew.bat --version
.\gradlew.bat clean
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

У Linux або macOS:

```bash
./gradlew --version
./gradlew clean
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew connectedDebugAndroidTest
```

`connectedDebugAndroidTest` потребує запущеного емулятора або підключеного телефона. Після першої успішної Android-збірки перевірте Room export: KSP має створити схему Room версії 4. Цей файл не можна реконструювати вручну. Закомітьте його лише після того, як Room згенерувала його реальною збіркою.

## Сервер

```bash
cd server
npm ci
npm test
npm start
```

Для Android-емулятора локальний сервер доступний за адресою `http://10.0.2.2:8080`; на фізичному телефоні потрібно вказати IP-адресу комп'ютера в тій самій локальній мережі й дозволити з'єднання у firewall. Не плутайте адресу емулятора `10.0.2.2` з адресою, доступною з фізичного пристрою.

## Перевірка доменної логіки без Android Studio

```bash
python3 tools/verify/check_kotlin.py
python3 tools/verify/check_imports.py
python3 tools/verify/check_android_imports.py
python3 tools/verify/check_consistency.py
python3 tools/verify/check_resources.py
python3 tools/verify/migration_port_test.py
python3 tools/verify/sync_logic_port_test.py
python3 tools/verify/run_kotlin_tests.py
```

Ці скрипти не замінюють Android Gradle build, Room KSP, Compose compilation або інструментальні тести. `migration_port_test.py` запускає витягнуті SQL-міграції на SQLite, але не замінює `MigrationTestHelper`.

## Перевірка мікрофона на пристрої

1. Установіть Debug-збірку на реальний Android-телефон і відкрийте тестову пісню з відомою MIDI-мелодією.
2. Дозвольте доступ до мікрофона. На екрані готовності перевірте рівень сигналу та появу ноти під час голосу.
3. Виконайте тест у навушниках, потім окремо через динамік. Під час оцінювання через динамік перевірте, чи музика сама не зараховується як голос.
4. Повторіть запис із тихим голосом, низьким голосом, вібрато, паузою та короткими нотами.
5. Перевірте паузу/продовження, згортання, системне переривання, від'єднання навушників і Bluetooth-маршрут.
6. Прослухайте збережений WAV, перевірте його тривалість і те, що мікрофон зупиняється після виходу з караоке.

Запишіть модель телефона, версію Android і фактичний результат для кожного сценарію в `docs/19-test-protocol.md`. Не ставте статус «пройдено», доки сценарій не виконаний на пристрої.

## Мінімальний демонстраційний сценарій

- Додати локальну пісню з MP3/M4A та обкладинкою.
- Імпортувати MIDI, вибрати доріжку, перевірити зсув і темп.
- Додати LRC або синхронізувати текст вручну; змінити час одного рядка.
- Виконати пісню з мікрофоном і переглянути деталізацію нот.
- Виконати пісню без MIDI й переконатися, що результат підписаний як участь.
- Записати авторський еталон, залишити чернетку, затвердити нову версію та перевірити список версій.
- Перевірити історію, статистику, обкладинку, видалення пісні й повторний запуск застосунку.
- Повторити локальні сценарії без інтернету; серверні функції перевірити окремо.
