# Розгортання сервера

Потрібен Linux-сервер із Docker та Docker Compose, домен з A-записом на цей сервер і відкриті порти 80 та 443.

## Перший запуск

```
git clone https://github.com/tiktakia2006/KaraokeStudio.git /opt/karaoke-studio
cd /opt/karaoke-studio
cp deploy/.env.example deploy/.env
```

У `deploy/.env` задайте `DOMAIN`, довгі випадкові `JWT_SECRET` і `METRICS_TOKEN` (наприклад, `openssl rand -base64 48`) та `ADMIN_USERNAMES` (власне ім'я, не `admin`: сервер у production не стартує з передбачуваним іменем). Файл `.env` у git не потрапляє.

```
docker compose up -d --build
```

Caddy сам отримає сертифікат Let's Encrypt для домену. Перевірка: `https://<домен>/ready` (готовність: база, міграції, сховище записів) і `https://<домен>/health` (процес живий). Адміністративна сторінка: `https://<домен>/admin`. Користувач зі списку `ADMIN_USERNAMES` отримує роль адміністратора під час реєстрації, тому зареєструйтеся з таким іменем до публікації адреси застосунку.

База, записи голосу й резервні копії лежать у томі `karaoke-data` (`/data` у контейнері): `karaoke.db`, `recordings/`, `backups/`.

## Моніторинг

Метрики віддаються на `/metrics` лише з токеном і не проксюються назовні. Щоб підняти Prometheus:

```
printf '%s' "$METRICS_TOKEN" > deploy/metrics-token
docker compose --profile monitoring up -d
```

Prometheus слухає лише `127.0.0.1:9090`. Для перегляду з комп’ютера: `ssh -L 9090:127.0.0.1:9090 користувач@сервер`.

Журнал: `docker compose logs -f server` або вкладка «Журнал» на сторінці `/admin`.

## Оновлення

Автоматично: workflow `Deploy` збирає образ, публікує його в GitHub Container Registry і перезапускає сервіс по SSH. Вручну:

```
git pull --ff-only
docker compose up -d --build
```

## Резервне копіювання

Сервер сам створює копію бази раз на `BACKUP_INTERVAL_HOURS` годин і зберігає `BACKUP_KEEP` останніх. Копію можна зробити й вручну:

```
docker compose exec server node tools/backup.js /data/karaoke.db /data/backups 7
```

Відновлення: зупиніть сервер, замініть `karaoke.db` у томі потрібною копією, запустіть знову.

## Перевірка після розгортання

Наскрізна перевірка проти живого сервера (реєстрація, вхід, оновлення токена, каталог, синхронізація, запис голосу, експорт, видалення облікового запису):

```
docker compose exec server node tools/smoke.js --url http://127.0.0.1:8080
docker compose exec server node tools/dbcheck.js /data/karaoke.db
```

`smoke.js` завершується кодом 0, лише якщо всі кроки пройшли, `dbcheck.js` повертає 1 за порушення цілісності або непримінені міграції.

## Налаштування

Усі параметри читаються зі змінних середовища й перевіряються під час старту: у production сервер не запуститься з типовим або коротшим за 32 символи `JWT_SECRET`, з нечисловими значеннями чи суперечливими таймаутами. Перелік і значення за замовчуванням: `server/.env.example`.

| Параметр | Призначення |
|---|---|
| `MAX_INFLIGHT` | Скільки запитів обробляється одночасно; зайві отримують 503 з `Retry-After`, службові маршрути не відсікаються |
| `KEEP_ALIVE_TIMEOUT_MS`, `HEADERS_TIMEOUT_MS`, `REQUEST_TIMEOUT_MS` | Таймаути HTTP-сервера; keep-alive Node (61 с) більший за простій з’єднань у Caddy (50 с), щоб проксі не потрапляв на закрите з’єднання |
| `SHUTDOWN_GRACE_MS` | Скільки чекати завершення активних запитів після SIGTERM |
| `CORS_ORIGINS` | Дозволені origin для браузерних клієнтів, порожньо означає вимкнено |
| `DB_SYNCHRONOUS`, `DB_CACHE_KB`, `DB_MMAP_MB`, `DB_WAL_AUTOCHECKPOINT` | Параметри SQLite |

Зупинка (`docker compose stop`, `systemctl stop`) коректна: `/ready` одразу віддає 503, нові відповіді йдуть із `Connection: close`, активні запити доробляються, база закривається з контрольною точкою WAL.

## Без Docker

```
sudo useradd --system --home /opt/karaoke-studio karaoke
sudo install -d -o karaoke -g karaoke /etc/karaoke
sudo cp server/.env.example /etc/karaoke/server.env
sudo cp deploy/karaoke-server.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now karaoke-server
```

Перед запуском заповніть `/etc/karaoke/server.env` (зокрема `JWT_SECRET`, `HOST=127.0.0.1`, `TRUST_PROXY=true` за зворотним проксі). Юніт працює від окремого користувача, із забороною підвищення прав і записом лише в `/var/lib/karaoke`.
