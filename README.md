# Pulse Music

Мобільний аудіострімінг-застосунок для Android з власним бекендом. Дозволяє шукати та слухати треки, формувати плейлисти, ставити вподобання, завантажувати власні аудіофайли та кешувати музику для офлайн-відтворення.

## Структура репозиторію

- `client/` — Android-клієнт (Kotlin, Jetpack Compose, Media3 ExoPlayer, Hilt, Retrofit, Room).
- `server/` — серверна частина (TypeScript, NestJS у монорепозиторії Nx, Mongoose, Redis, MinIO SDK).
- `docker-compose.yaml` — контейнери для MongoDB, Redis і MinIO.
- `api-docs.md` — опис REST API ендпоінтів.

## Локальний запуск

### Інфраструктура

Скопіюйте `.env.example` у `.env`, за потреби змініть значення і підніміть сервіси:

```bash
cp .env.example .env
docker compose up -d
```

### Сервер

```bash
cd server
npm install
npx nx serve server
```

### Android-клієнт

Відкрийте папку `client/` в Android Studio, синхронізуйте Gradle і запустіть модуль `app` на емуляторі або пристрої. За потреби в `client/local.properties` можна перевизначити `API_BASE_URL`, `API_FILE_URL` та `BACKEND_HOSTS`.

### Тести

```bash
# Android unit-тести
cd client
./gradlew testDebugUnitTest

# Серверні тести
cd server
npx nx test server
```

## Команда

- **Нужин Олександр** (`ТВ-32`) — Android-клієнт: інтерфейс Jetpack Compose, навігація, каталог та пошук треків, плеєр Media3 ExoPlayer, локальний кеш Room, робота з аудіофайлами.
- **Харченко Ярослав** (`ТВ-32`) — серверна частина на NestJS (API, JWT-авторизація, MongoDB, Redis, MinIO, Docker) та окремі модулі клієнтської інтеграції.
