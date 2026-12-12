# Диаграмма последовательности обработки аудио

```mermaid
sequenceDiagram
    actor Client as Веб / Android
    participant API as Backend REST API
    participant DB as PostgreSQL backend
    participant ML as ML API
    participant Kafka as Kafka (ml-job-results)
    participant Listener as AudioResultListener

    Client->>API: POST /api/v1/audio (file, options)
    API->>API: Валидация файла и options, создание UUID
    API->>DB: Сохранить метаданные (RECEIVED)
    DB-->>API: Запись сохранена
    API->>ML: POST /api/v1/ml/jobs (requestId, recordId, file, options)

    alt ML-сервис принял задание
        ML-->>API: jobId, recordId, status
        API->>DB: Сохранить jobId и обновить статус
        API-->>Client: 202 Accepted (id, requestId, recordId, status)

        Note over ML,Kafka: Асинхронная обработка аудио
        ML->>Kafka: MlJobResultEvent (recordId, jobId, status)
        Kafka->>Listener: Доставка события Avro
        Listener->>DB: Найти запись по recordId с блокировкой
        alt Запись найдена, jobId соответствует, результат ещё не завершён
            alt COMPLETED
                Listener->>DB: Сохранить JSON транскрипта и анализа, статус COMPLETED
            else FAILED
                Listener->>DB: Сохранить статус FAILED и сообщение об ошибке
            else Промежуточный статус
                Listener->>DB: Обновить статус PROCESSING
            end
        else Запись отсутствует, jobId не совпадает или результат уже завершён
            Note over Listener,DB: Событие игнорируется
        end

        loop Polling до завершения обработки
            Client->>API: GET /api/v1/audio/{id}
            API->>DB: Получить метаданные записи пользователя
            DB-->>API: Текущий статус и resultAvailable
            API-->>Client: 200 OK
        end

        opt Результат готов
            Client->>API: GET /api/v1/audio/{id}/result
            API->>DB: Получить сохранённый результат
            DB-->>API: JSON транскрипта и анализа
            API-->>Client: 200 OK (JSON-вложение)
        end
    else Ошибка обращения к ML-сервису или открытый circuit breaker
        API->>DB: Отметить загрузку как FAILED, если она ещё не COMPLETED
        API-->>Client: 502 Bad Gateway или 503 Service Unavailable
    end
```

- `id` — идентификатор загрузки в backend, используется в пользовательских API-маршрутах.
- `requestId` — идентификатор запроса к ML-сервису, сохраняется при повторных попытках отправки.
- `recordId` — идентификатор записи для сопоставления входящего Kafka-события.
- `jobId` — идентификатор задания, выданный ML-сервисом.

Kafka-событие может поступить до получения HTTP-ответа от ML-сервиса. Backend сохраняет запись до отправки файла, поэтому listener уже может найти её по `recordId`. Подтверждение отправки не понижает статус записи, которая успела перейти в `PROCESSING` или `COMPLETED`. Повторное событие для завершённой записи игнорируется, чтобы сохранить пользовательские правки транскрипта.
