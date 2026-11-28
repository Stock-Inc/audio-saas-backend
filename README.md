# Sonora Audio SaaS Backend

Spring Boot backend для авторизации через Keycloak, хранения и обработки аудио, получения результатов через Kafka и организации аудиотеки по папкам и тегам.

Актуальные документы:

- [контракт для frontend](docs/frontend-api.md);
- [Android API на Kotlin и Jetpack Compose с примерами Retrofit и JSON](docs/mobile-api.md);
- Swagger UI после запуска: `http://localhost:8081/swagger-ui.html`;
- OpenAPI JSON: `http://localhost:8081/v3/api-docs`.

При добавлении или изменении API обновляйте Swagger и оба Markdown-гайда в том же изменении. В Markdown приводите путь, параметры, копируемые примеры запроса и ответа, HTTP-коды и побочные эффекты операции.

## Архитектура

```text
Frontend
   │ session cookie или Bearer JWT
   ▼
Backend :8081 ──► PostgreSQL :5432
   │ multipart + requestId/recordId
   ▼
ML service :8084 ──► Whisper :8000 (или mock-режим)
   │ Avro MlJobResultEvent
   ▼
Kafka :9092 ◄──► Schema Registry :8085
   │
   └────────────► Backend сохраняет JSON-результат

Keycloak :9090 обслуживает login/registration flow.
```

## Быстрый старт

Требования: Docker Desktop с Compose. Для запуска без Docker также нужны Java 25 и Maven; рекомендуемый способ — Maven Wrapper.

1. Создайте локальный env-файл:

```powershell
Copy-Item .env.example .env
```

2. Заполните пустые пароли/секреты в `.env`. Не коммитьте этот файл.

3. Запустите локальный стек:

```powershell
docker compose -f docker-compose.yaml up --build -d
```

4. Проверьте:

- backend health: `http://localhost:8081/actuator/health`;
- Swagger: `http://localhost:8081/swagger-ui.html`;
- Keycloak: `http://localhost:9090`;
- ML Swagger: `http://localhost:8084/swagger-ui.html`.

Остановить стек:

```powershell
docker compose -f docker-compose.yaml down
```

Volumes с данными при обычном `down` сохраняются.

## Основные настройки

| Переменная | Назначение |
| --- | --- |
| `DATABASE`, `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | PostgreSQL backend |
| `AUDIO_PROCESSOR_URL` | `POST /api/v1/ml/jobs` внешнего ML-сервиса |
| `AUDIO_KAFKA_TOPIC_JOB_RESULTS` | входной topic результата, по умолчанию `ml-job-results` |
| `KEYCLOAK_CLIENT_SECRET` | secret confidential client `spring-app` |
| `KEYCLOAK_PUBLIC_URL` | issuer/browser URL realm |
| `KEYCLOAK_BACKCHANNEL_URL` | URL Keycloak, доступный backend |
| `FRONTEND_SUCCESS_URL` | SPA callback после успешного OAuth2-login |
| `CORS_ALLOWED_ORIGINS` | разрешённые frontend origins через запятую |
| `ML_PROCESSING_MOCK_ENABLED` | безопасный mock ML-обработки для локальной разработки |

В Docker Compose backend получает внутренние адреса `postgres`, `keycloak`, `kafka`, `schema-registry`; host-порты предназначены для запуска тестов и инструментов с машины разработчика.

Оригиналы новых загрузок хранятся в PostgreSQL блоками и выдаются с поддержкой HTTP Range. Учитывайте объём исходных файлов при выделении места и резервном копировании базы. Очистка корзины удаляет блоки вместе с записью и результатом.

## Тесты

```powershell
.\mvnw.cmd test
```

Для интеграционных тестов используйте отдельную тестовую базу PostgreSQL. После настройки `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `KEYCLOAK_CLIENT_SECRET`, `CORS_ALLOWED_ORIGINS` и `AUDIO_PROCESSOR_URL` можно проверить загрузку, миграции, проигрывание, массовую корзину, правки и экспорт без запуска ML-сервиса:

```powershell
$env:RUN_EXTERNAL_INTEGRATION_TESTS = "true"
$env:SPRING_KAFKA_LISTENER_AUTO_STARTUP = "false"
.\mvnw.cmd "-Dtest=AudioFeaturesIntegrationTests" test
```

Для сквозного теста `AudioPipelineIntegrationTests` оставьте Kafka listener включённым и задайте адреса запущенных Kafka, Schema Registry и ML-сервиса. Для локального прогона ML-сервис можно запустить с `ML_PROCESSING_MOCK_ENABLED=true`.

## API в двух словах

- `GET /oauth2/authorization/keycloak` — начать login/registration flow;
- `GET /api/v1/auth/me` — текущий пользователь;
- `POST /api/v1/audio` — загрузить `file` + JSON `options`;
- `GET /api/v1/audio` — аудиотека и фильтры;
- `GET /api/v1/audio/{id}/result` — скачать готовый JSON;
- `PATCH /api/v1/audio/{id}` — переименовать запись, сохранив исходное имя файла.
- `GET` и `HEAD /api/v1/audio/{id}/original` — поток аудио с перемоткой и заголовки исходного файла.
- `GET` и `PATCH /api/v1/audio/{id}/transcript` — просмотр и правка сегментов. `GET /api/v1/audio/{id}/transcript/export` — экспорт в TXT, SRT или VTT.
- `DELETE /api/v1/audio/{id}`, `GET /api/v1/audio/trash` и `POST /api/v1/audio/{id}/restore` — корзина с восстановлением в течение 30 дней.
- `POST /api/v1/audio/trash` и `POST /api/v1/audio/trash/restore` — массовое удаление и восстановление.
- `/api/v1/folders` и `/api/v1/tags` — организация библиотеки.
- `GET /api/v1/folders/{id}/children` — непосредственные подпапки. [Примеры запросов и JSON](docs/frontend-api.md#json-папки-и-навигация-по-вложенным-папкам).

- `PATCH /api/v1/folders/{id}` и `PATCH /api/v1/tags/{id}` — переименование. `DELETE` по тем же путям — удаление.
- `GET /api/v1/audio?sort=NAME_ASC` — сортировка файлов. Доступны название, дата загрузки и размер.
- `GET /api/v1/audio/search` — поиск по названию, исходному имени, тексту транскрипта и анализа. Сначала идут совпадения по названию или имени.

Полные тела запросов, ответы, статусы и TypeScript-примеры находятся в [frontend-api.md](docs/frontend-api.md).
