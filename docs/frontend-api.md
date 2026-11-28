# Контракт backend API для frontend

Для Android есть отдельный [гайд по Kotlin, Compose и Bearer JWT](mobile-api.md).

Базовый URL локально: `http://localhost:8081`.

Интерактивный Swagger: `http://localhost:8081/swagger-ui.html`. Машиночитаемый OpenAPI: `http://localhost:8081/v3/api-docs`.

- [Авторизация](#авторизация) и [справочник по маршрутам](#справочник-по-маршрутам)
- [Загрузка](#загрузка-аудио), [статусы](#статусы-и-polling) и [скачивание результата](#результат)
- [Список файлов](#аудиотека-и-фильтры) и [поиск](#поиск-по-аудиотеке)
- [Папки, теги и перемещение](#папки-и-теги)
- [Ошибки](#ошибки) и [CORS](#cors)

## Авторизация

Backend принимает два варианта авторизации:

- browser session cookie `JSESSIONID` после OAuth2-login через Keycloak;
- `Authorization: Bearer <access-token>` для клиентов, которые сами получают JWT.

Для SPA рекомендуется backend-session flow:

1. Перенаправить браузер на `GET /oauth2/authorization/keycloak`.
2. Пользователь входит или регистрируется в Keycloak.
3. Keycloak вызывает backend callback `/login/oauth2/code/keycloak`.
4. Backend создаёт сессию и перенаправляет браузер на `FRONTEND_SUCCESS_URL` (по умолчанию `http://localhost:3000/auth/callback`).
5. Страница `/auth/callback` вызывает `GET /api/v1/auth/me` с `credentials: "include"`.

```ts
export function login(): void {
  window.location.assign(
    "http://localhost:8081/oauth2/authorization/keycloak",
  );
}

export async function getCurrentUser() {
  const response = await fetch("http://localhost:8081/api/v1/auth/me", {
    credentials: "include",
  });

  if (response.status === 401) return null;
  if (!response.ok) throw new Error(`auth/me: ${response.status}`);
  return response.json() as Promise<{
    id: string;
    username: string | null;
    email: string | null;
  }>;
}
```

Не передавайте OAuth-токены через query string. При cookie-авторизации добавляйте `credentials: "include"` ко всем API-запросам.

Пример ответа `200` для `GET /api/v1/auth/me`. Поля `username` и `email` могут быть `null`.

```json
{
  "id": "8f02cd17-f1ef-4c0f-a6fd-9eb57a6f7281",
  "username": "user123",
  "email": "user@example.com"
}
```

## Справочник по маршрутам

Все маршруты `/api/v1` требуют сессию или Bearer access token. При отсутствии авторизации ответом будет `401`. Для JSON-тел отправляйте `Content-Type: application/json`. Идентификаторы в путях и фильтрах передаются как UUID. Символ `—` означает, что у запроса нет тела или в таблице нет дополнительных прикладных ошибок.

| Метод и путь | Входные данные | Успешный ответ | Прикладные ошибки |
| --- | --- | --- | --- |
| `GET /api/v1/auth/me` | — | `200`, `{ id, username, email }` | — |
| `POST /api/v1/audio` | Multipart с частями `file` и `options` | `202`, `AudioUploadAccepted` | `400`, `413`, `415`, `502`, `503` |
| `GET /api/v1/audio` | Параметры `folderId`, `tagId`, `sort` | `200`, `AudioFile[]` | `400` |
| `GET /api/v1/audio/search` | Обязательный `q`, необязательный `offset` | `200`, до 50 объектов `AudioFile` | `400` |
| `GET /api/v1/audio/{id}` | ID загрузки | `200`, `AudioFile` | `400`, `404` |
| `PATCH /api/v1/audio/{id}` | `{ title }` | `200`, `AudioFile` | `400`, `404` |
| `DELETE /api/v1/audio/{id}` | ID загрузки | `204`, без тела | `400`, `404` |
| `GET /api/v1/audio/trash` | — | `200`, `TrashedAudio[]` | — |
| `POST /api/v1/audio/trash` | `{ audioIds }` | `204`, без тела | `400`, `404` |
| `POST /api/v1/audio/trash/restore` | `{ audioIds }` | `200`, `AudioFile[]` | `400`, `404` |
| `POST /api/v1/audio/{id}/restore` | ID загрузки | `200`, `AudioFile` | `400`, `404` |
| `GET /api/v1/audio/{id}/result` | ID загрузки | `200`, JSON-вложение | `400`, `404`, `409` |
| `GET /api/v1/audio/{id}/original` | Необязательный заголовок `Range` | `200` или `206`, байты аудио | `400`, `404`, `416` |
| `HEAD /api/v1/audio/{id}/original` | ID загрузки | `200`, заголовки без тела | `400`, `404` |
| `GET /api/v1/audio/{id}/transcript` | ID загрузки | `200`, `Transcript` | `400`, `404`, `409` |
| `PATCH /api/v1/audio/{id}/transcript` | `{ segments }` | `200`, `Transcript` | `400`, `404`, `409` |
| `GET /api/v1/audio/{id}/transcript/export` | `format=txt\|srt\|vtt` | `200`, файл в UTF-8 | `400`, `404`, `409` |
| `PUT /api/v1/audio/{id}/folder` | `{ folderId }` | `200`, `AudioFile` | `400`, `404` |
| `PUT /api/v1/audio/folder` | `{ audioIds, folderId }` | `200`, `AudioFile[]` | `400`, `404` |
| `PUT /api/v1/audio/{id}/tags` | `{ tagIds }` | `200`, `AudioFile` | `400`, `404` |
| `GET /api/v1/folders` | — | `200`, `Folder[]` | — |
| `GET /api/v1/folders/null/children` | — | `200`, корневые `Folder[]` | — |
| `GET /api/v1/folders/{id}/children` | ID родительской папки | `200`, непосредственные подпапки `Folder[]` | `400`, `404` |
| `POST /api/v1/folders` | `{ name, parentId? }` | `201`, `Folder` | `400`, `404`, `409` |
| `PATCH /api/v1/folders/{id}` | `{ name }` | `200`, `Folder` | `400`, `404`, `409` |
| `DELETE /api/v1/folders/{id}` | ID папки | `204`, без тела | `400`, `404`, `409` |
| `GET /api/v1/tags` | — | `200`, `Tag[]` | — |
| `POST /api/v1/tags` | `{ name }` | `201`, `Tag` | `400`, `409` |
| `PATCH /api/v1/tags/{id}` | `{ name }` | `200`, `Tag` | `400`, `404`, `409` |
| `DELETE /api/v1/tags/{id}` | ID тега | `204`, без тела | `400`, `404` |

## Корзина

По кнопке «Удалить» отправьте `DELETE /api/v1/audio/{id}` без тела. После `204 No Content` уберите карточку из библиотеки и результатов поиска. Пока файл в корзине, обычные маршруты карточки, скачивания результата и изменения папки или тегов вернут `404`. Повторное удаление до истечения срока возвращает `204` и сохраняет исходную дату удаления.

`GET /api/v1/audio/trash` возвращает корзину текущего пользователя, начиная с недавно удалённых файлов. Для пустой корзины ответ `200 OK` содержит `[]`.

```ts
type TrashedAudio = {
  audio: AudioFile;
  deletedAt: string;
  expiresAt: string;
};
```

Пример ответа `GET /api/v1/audio/trash`:

```json
[
  {
    "audio": {
      "id": "7747f2c4-c6c0-4b48-9e80-724bb8a85938",
      "requestId": "5216d040-baaa-4c9f-b179-578bb339c311",
      "recordId": "ecaf85d6-7ff8-4325-9ec8-113de71c9db3",
      "processingJobId": "c1c2ecfb-6605-4e56-88c1-b75a40949934",
      "originalFilename": "meeting.wav",
      "title": "Встреча по запуску",
      "originalAvailable": true,
      "contentType": "audio/wav",
      "sizeBytes": 98304,
      "status": "COMPLETED",
      "errorMessage": null,
      "folder": null,
      "tags": [],
      "resultAvailable": true,
      "resultFilename": "meeting-result.json",
      "resultSizeBytes": 320,
      "createdAt": "2026-11-24T12:00:00Z",
      "updatedAt": "2026-11-25T12:00:00Z"
    },
    "deletedAt": "2026-11-25T12:00:00Z",
    "expiresAt": "2026-12-25T12:00:00Z"
  }
]
```

Используйте `audio.id` для восстановления, а `expiresAt` в формате ISO 8601 для отображения срока. `POST /api/v1/audio/{id}/restore` без тела возвращает восстановленный `AudioFile` с кодом `200`. Файл возвращается в прежнюю папку или в корень, если папка была удалена. В течение 30 суток сохраняются оригинал при его наличии, отредактированный результат и действующие привязки тегов. По истечении срока файл исчезает из корзины, восстановление возвращает `404`, а фоновая очистка удаляет запись, результат и байты оригинала из базы.

```ts
const base = "http://localhost:8081/api/v1/audio";
const audioId = "7747f2c4-c6c0-4b48-9e80-724bb8a85938";
const options = { credentials: "include" } as const;

const removed = await fetch(`${base}/${audioId}`, { ...options, method: "DELETE" });
if (removed.status !== 204) throw new Error(`DELETE audio: ${removed.status}`);

const trash = await fetch(`${base}/trash`, options);
if (!trash.ok) throw new Error(`GET trash: ${trash.status}`);
const items: TrashedAudio[] = await trash.json();

// По кнопке «Восстановить» используйте ID из выбранной карточки.
const restored = await fetch(`${base}/${audioId}/restore`, { ...options, method: "POST" });
if (!restored.ok) throw new Error(`POST restore: ${restored.status}`);
const audio: AudioFile = await restored.json();
```

Для массового удаления используйте `POST /api/v1/audio/trash`, для восстановления — `POST /api/v1/audio/trash/restore`. Оба запроса принимают JSON с массивом из 1–100 уникальных идентификаторов. Повторяющиеся идентификаторы обрабатываются один раз.

```json
{"audioIds":["7747f2c4-c6c0-4b48-9e80-724bb8a85938","ecaf85d6-7ff8-4325-9ec8-113de71c9db3"]}
```

Массовое удаление отвечает `204`, массовое восстановление — `200` с массивом `AudioFile`. Сопоставляйте элементы по `id`. При недоступном файле весь запрос возвращает `404` и сохраняет прежнее состояние всех записей.

## Загрузка аудио

`POST /api/v1/audio`, `Content-Type: multipart/form-data`.

Frontend отправляет только две части:

| Часть | Тип | Обязательность |
| --- | --- | --- |
| `file` | непустой файл с исходным именем и MIME-типом | да |
| `options` | JSON-объект с `Content-Type: application/json` | да |

Бэкенд принимает файл размером до `1000MB`, весь multipart-запрос — до `1100MB`. Из исходного имени сохраняется последний компонент пути, максимум 255 символов. При отсутствии MIME-типа бэкенд использует `application/octet-stream`. Объект `options` передаётся в ML-сервис, например с флагами `diarization`, `summary` и `tasks`. Идентификаторы `requestId` и `recordId` создаёт бэкенд.

```ts
interface AudioUploadAccepted {
  id: string;
  requestId: string;
  recordId: string;
  status: AudioStatus;
}

export async function uploadAudio(file: File) {
  const form = new FormData();
  form.append("file", file);
  form.append(
    "options",
    new Blob(
      [JSON.stringify({
        diarization: true,
        summary: true,
        tasks: true,
      })],
      { type: "application/json" },
    ),
  );

  const response = await fetch("http://localhost:8081/api/v1/audio", {
    method: "POST",
    credentials: "include",
    body: form,
  });

  if (!response.ok) throw new Error(`upload: ${response.status}`);
  return response.json() as Promise<AudioUploadAccepted>;
}
```

Не задавайте общий заголовок `Content-Type` вручную: браузер должен добавить multipart boundary.

Успех — `202 Accepted`:

```json
{
  "id": "7747f2c4-c6c0-4b48-9e80-724bb8a85938",
  "requestId": "3e983854-c2ba-4d12-af8b-a8e2086c1370",
  "recordId": "a96725b4-df5e-41bb-92c3-3ec3786f8621",
  "status": "FORWARDED"
}
```

`id` — основной идентификатор для последующих frontend-запросов. `requestId`, `recordId` и `processingJobId` полезны для диагностики, но не нужны для навигации UI.

При сетевой ошибке во время загрузки проверьте список файлов перед повторной отправкой. Исходный запрос мог дойти до бэкенда.

## Статусы и polling

| Статус | Значение для UI |
| --- | --- |
| `RECEIVED` | бэкенд зарегистрировал загрузку |
| `FORWARDED` | ML-сервис принял задание |
| `PROCESSING` | транскрипция или анализ выполняются |
| `COMPLETED` | результат можно скачать |
| `FAILED` | обработка завершилась ошибкой; показать `errorMessage` |

Текущая версия не отправляет WebSocket/SSE-уведомления. После `202` опрашивайте `GET /api/v1/audio/{id}` с разумным интервалом, например 2–5 секунд, и остановитесь на `COMPLETED` или `FAILED`.

```ts
export async function getAudio(id: string): Promise<AudioFile> {
  const response = await fetch(`http://localhost:8081/api/v1/audio/${id}`, {
    credentials: "include",
  });
  if (!response.ok) throw new Error(`audio: ${response.status}`);
  return response.json();
}
```

## Аудиотека и фильтры

| Метод | URL | Назначение |
| --- | --- | --- |
| `GET` | `/api/v1/audio` | все файлы пользователя, новые сначала |
| `GET` | `/api/v1/audio?folderId={uuid}` | файлы папки |
| `GET` | `/api/v1/audio?folderId=null` | файлы в корне библиотеки, можно добавить `tagId` |
| `GET` | `/api/v1/audio?tagId={uuid}` | файлы с тегом |
| `GET` | `/api/v1/audio?folderId={uuid}&tagId={uuid}` | пересечение двух фильтров |
| `GET` | `/api/v1/audio/{id}` | один файл |

Основные поля `AudioFile`:

```ts
type AudioStatus =
  | "RECEIVED"
  | "FORWARDED"
  | "PROCESSING"
  | "COMPLETED"
  | "FAILED";

interface Folder {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
  updatedAt: string;
}

interface Tag {
  id: string;
  name: string;
  createdAt: string;
}

interface AudioFile {
  id: string;
  requestId: string;
  recordId: string;
  processingJobId: string | null;
  originalFilename: string;
  title: string;
  originalAvailable: boolean;
  contentType: string;
  sizeBytes: number;
  status: AudioStatus;
  errorMessage: string | null;
  folder: Folder | null;
  tags: Tag[];
  resultAvailable: boolean;
  resultFilename: string | null;
  resultSizeBytes: number | null;
  createdAt: string;
  updatedAt: string;
}
```

Добавьте `sort` к любому запросу списка файлов. Например, `GET /api/v1/audio?folderId=null&sort=NAME_ASC`.

| Значение `sort` | Порядок |
| --- | --- |
| `NEWEST` (по умолчанию), `OLDEST` | по времени загрузки, сначала новые или старые |
| `NAME_ASC`, `NAME_DESC` | по отображаемому названию без учёта регистра, по возрастанию или убыванию |
| `SIZE_ASC`, `SIZE_DESC` | по размеру в байтах, по возрастанию или убыванию |

При совпадении основного значения порядок определяется UUID файла. Неизвестное значение `sort` даёт `400`.

Список возвращается целиком. Если подходящих файлов нет, ответ содержит `[]`. UUID папки или тега, которого нет у пользователя, также даёт пустой список. Карточка возвращает `404`, если файл отсутствует или недоступен. Используйте `id` загрузки, `title` для заголовка, `originalAvailable` для плеера и `resultAvailable` для кнопки скачивания JSON. `createdAt` и `updatedAt` передаются как даты ISO 8601 в UTC.

## Переименование

`PATCH /api/v1/audio/{id}` с телом `{"title":"Встреча по запуску"}` возвращает обновлённый `AudioFile`. До переименования `title` совпадает с `originalFilename`. Название должно содержать от 1 до 255 символов и хотя бы один непробельный символ. Пробелы по краям убираются. В поиске продолжают работать новое название и исходное имя.

## Плеер и таймкоды

Оригинал доступен для новых загрузок сразу после сохранения, в том числе пока ML обрабатывает запись. Старые записи получают `originalAvailable: false`. В этом случае скройте плеер. Исходное аудио выдаётся только владельцу активной записи.

```ts
const player = document.querySelector<HTMLAudioElement>("#audio-player")!;
player.crossOrigin = "use-credentials";
player.src = `http://localhost:8081/api/v1/audio/${audio.id}/original`;

// При нажатии на строку транскрипта после загрузки метаданных плеера.
if (segment.start !== null) {
  player.currentTime = segment.start;
  await player.play();
}
```

Пример использует cookie-сессию. Нативный тег `<audio>` сам запрашивает диапазоны при перемотке. Для приложения с Bearer используйте плеер или транспорт, способный добавлять `Authorization` к каждому запросу диапазона.

Запрос `Range: bytes=0-4095` при размере 98 304 байта возвращает `206 Partial Content` с `Content-Range: bytes 0-4095/98304` и `Content-Length: 4096`. Поддерживаются также открытый диапазон `bytes=4096-` и диапазон от конца `bytes=-1024`. Без диапазона и при нескольких диапазонах ответ `200` содержит файл целиком. При недоступном диапазоне ответ `416` возвращает `Content-Range: bytes */98304`. `HEAD` возвращает длину и `Accept-Ranges: bytes` без тела.

## Транскрипт и экспорт

`GET /api/v1/audio/{id}/transcript` возвращает сегменты. `index` — позиция от нуля для редактирования, `id` — необязательный идентификатор из ML. Таймкоды `start` и `end` передаются в секундах и могут быть `null`.

```json
{
  "segments": [
    {"index":0,"id":null,"speaker":"Анна","start":1.125,"end":3.5,"text":"Обсудили сроки."}
  ]
}
```

Передайте в `PATCH /api/v1/audio/{id}/transcript` от 1 до 500 изменённых сегментов, каждый с уникальным `index` и полным новым `text` длиной до 10 000 символов. Чтобы сохранить имя спикера, передайте текущее значение. `null`, пустой или пропущенный `speaker` убирает имя. Максимальная длина имени — 255 символов.

```json
{"segments":[{"index":0,"speaker":"Анна","text":"Согласовали выпуск на пятницу."}]}
```

Ответ `200` имеет ту же форму, что и GET. Правки сразу отражаются в поиске, в JSON-результате и в экспорте. Таймкоды, анализ и порядок сегментов сохраняются. При отсутствии транскрипта сервер возвращает `409`.

`GET /api/v1/audio/{id}/transcript/export?format=srt` возвращает вложение с исправленным текстом. Доступны `txt`, `srt` и `vtt`. Имя вложения передаётся в `Content-Disposition`. При экспорте субтитров сегменты без пригодных таймкодов пропускаются.

## Результат

`GET /api/v1/audio/{id}/result` возвращает attachment с `Content-Type: application/json`.

- `200` — результат готов;
- `409` — у файла пока нет сохранённого результата. Если карточка в статусе `FAILED`, покажите `errorMessage`;
- `404` — файл не существует или принадлежит другому пользователю.

```ts
export async function downloadResult(audio: AudioFile): Promise<void> {
  const response = await fetch(
    `http://localhost:8081/api/v1/audio/${audio.id}/result`,
    { credentials: "include" },
  );
  if (!response.ok) throw new Error(`result: ${response.status}`);

  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = audio.resultFilename ?? "audio-result.json";
  link.click();
  URL.revokeObjectURL(url);
}
```

Структура JSON-файла:

```json
{
  "jobId": "99237d90-40b0-46a4-a4bf-1604eb07c56f",
  "recordId": "a96725b4-df5e-41bb-92c3-3ec3786f8621",
  "status": "COMPLETED",
  "transcript": {
    "segments": [
      {
        "id": 1,
        "speaker": "Speaker 1",
        "start": 0.0,
        "end": 2.5,
        "text": "Hello"
      }
    ]
  },
  "analysis": {
    "summary": "...",
    "topics": ["..."],
    "keyPoints": ["..."],
    "decisions": ["..."],
    "tasks": [{ "text": "...", "assignee": null }]
  }
}
```

`jobId` — идентификатор задания ML-сервиса (`processingJobId` в карточке). `start` и `end` обозначают границы сегмента в секундах. `transcript` или `analysis` могут быть `null`, если соответствующая обработка не запрашивалась или не вернула данные. У задачи без исполнителя `assignee` равен `null`.

## Поиск по аудиотеке

`GET /api/v1/audio/search?q=...` ищет по всей аудиотеке текущего пользователя. У поиска два условия совпадения. Файл попадает в выдачу, если выполняется хотя бы одно из них.

- **Название и исходное имя.** В `title` и `originalFilename` ищется вся строка запроса подряд, без учёта регистра. Например, `релиз` находит `Созвон по РЕЛИЗУ.wav`, а `.wav` находит имена с этой подстрокой. Символы `%` и `_` ищутся буквально. По названию и имени доступны и файлы без готового результата.
- **Содержимое.** Все значимые слова запроса должны встречаться в транскрипте и анализе одного файла. Поиск учитывает формы русских слов. Например, `план релиза` может найти `meeting.m4a` по фразе «обсудили планы релиза».

Сначала возвращаются точные совпадения названия или исходного имени целиком, затем частичные совпадения, затем совпадения только по содержимому. В каждой группе порядок уточняется по релевантности текста, затем по убыванию даты загрузки и по UUID. Файл возвращается один раз. `folderId`, `tagId` и `sort` применяются к `GET /api/v1/audio` для просмотра списка.

| Параметр | Контракт |
| --- | --- |
| `q` | Обязательная строка длиной 1–200 символов после удаления пробелов по краям |
| `offset` | Целое число от 0, по умолчанию 0. Для следующей страницы прибавьте 50 |

`200 OK` возвращает до 50 объектов `AudioFile`, и при отсутствии совпадений возвращает `[]`. Ответ не содержит общего количества. Если пришло меньше 50 объектов, это последняя страница. При изменении строки начинайте с `offset=0`. Некорректные параметры дают `400`. История поисковых запросов на сервере не хранится.

```ts
export async function searchAudio(
  query: string,
  offset = 0,
  signal?: AbortSignal,
): Promise<AudioFile[]> {
  const params = new URLSearchParams({ q: query, offset: String(offset) });
  const response = await fetch(`http://localhost:8081/api/v1/audio/search?${params}`, {
    credentials: "include",
    signal,
  });
  if (!response.ok) throw new Error(`audio/search: ${response.status}`);
  return response.json();
}
```

Передавайте исходную строку в `URLSearchParams`. При поиске по мере ввода отменяйте предыдущий запрос через `AbortController` или игнорируйте устаревший ответ.

## Папки и теги

| Метод | URL | Тело | Результат |
| --- | --- | --- | --- |
| `GET` | `/api/v1/folders` | — | плоский список папок с `parentId`, по имени |
| `GET` | `/api/v1/folders/{id}/children` | — | непосредственные подпапки, по имени |
| `GET` | `/api/v1/folders/null/children` | — | папки верхнего уровня с `parentId: null`, по имени |
| `POST` | `/api/v1/folders` | `{ "name": "Встречи", "parentId": null }` | `201`, корневая папка |
| `POST` | `/api/v1/folders` | `{ "name": "Интервью", "parentId": "uuid" }` | `201`, дочерняя папка |
| `PATCH` | `/api/v1/folders/{id}` | `{ "name": "Новая папка" }` | `200`, переименованная папка с тем же родителем |
| `DELETE` | `/api/v1/folders/{id}` | — | `204`, папка удалена, её файлы перемещены в корень |
| `GET` | `/api/v1/tags` | — | теги по имени |
| `POST` | `/api/v1/tags` | `{ "name": "Важное" }` | `201`, созданный тег |
| `PATCH` | `/api/v1/tags/{id}` | `{ "name": "Новый тег" }` | `200`, переименованный тег с теми же привязками |
| `DELETE` | `/api/v1/tags/{id}` | — | `204`, тег удалён вместе с привязками к файлам |
| `PUT` | `/api/v1/audio/{id}/folder` | `{ "folderId": "uuid" }` | обновлённый файл |
| `PUT` | `/api/v1/audio/{id}/folder` | `{ "folderId": null }` | файл перемещён в корень |
| `PUT` | `/api/v1/audio/folder` | `{ "audioIds": ["uuid"], "folderId": null }` | `200`, обновлённые файлы перемещены в корень |
| `PUT` | `/api/v1/audio/{id}/tags` | `{ "tagIds": ["uuid"] }` | обновлённый файл |

Передача пустого `tagIds` снимает с файла все теги. Поле `tagIds` обязательно, отсутствующий массив или JSON `null` дают `400`. Для массового перемещения отправляйте непустой массив `audioIds`. Повторяющийся UUID обрабатывается один раз. Если файл или целевая папка недоступны, сервер возвращает `404` и сохраняет прежнее расположение всех файлов. Сопоставляйте элементы ответа по `id`.

При создании и переименовании отправляйте `Content-Type: application/json` и непустое имя длиной до 100 символов. Сервер убирает пробелы по краям. Имена сравниваются без учёта регистра в пределах родительской папки или списка тегов аккаунта. Дубликат и попытка удалить папку с подпапками дают `409`. При удалении папки или тега аудиофайлы остаются в библиотеке. Чужой, отсутствующий или уже удалённый объект даёт `404`.

### JSON папки и навигация по вложенным папкам

`GET /api/v1/folders` возвращает все папки текущего пользователя одним массивом, отсортированным по имени. Если папок нет, ответ содержит `[]`.

```json
[
  {
    "id": "6de80c36-6c03-4a2e-8c03-57f8f1bf1b6a",
    "name": "Встречи",
    "parentId": null,
    "createdAt": "2026-11-18T08:00:00Z",
    "updatedAt": "2026-11-18T08:00:00Z"
  },
  {
    "id": "6de80c36-6c03-4a2e-8c03-57f8f1bf1b6b",
    "name": "Интервью",
    "parentId": "6de80c36-6c03-4a2e-8c03-57f8f1bf1b6a",
    "createdAt": "2026-11-18T09:00:00Z",
    "updatedAt": "2026-11-18T09:00:00Z"
  }
]
```

`id` — UUID папки, `parentId` — UUID её непосредственного родителя или `null` для корня. `createdAt` и `updatedAt` — даты и время в ISO 8601.

```js
// folders — массив из GET /api/v1/folders
const rootFolders = folders.filter(folder => folder.parentId === null);
const childFolders = folders.filter(folder => folder.parentId === openedFolderId);
```

Чтобы загрузить только подпапки «Встреч», отправьте `GET /api/v1/folders/6de80c36-6c03-4a2e-8c03-57f8f1bf1b6a/children`. Ответ `200 OK` содержит массив объектов той же формы. В этом примере массив содержит только «Интервью». Чтобы перейти глубже, вызовите тот же эндпоинт с ID «Интервью».

Папка без подпапок возвращает `200 OK` с телом `[]`. Некорректный UUID даёт `400`, запрос без авторизации — `401`, отсутствующая или недоступная папка — `404`.

Для загрузки аудиофайлов открытой папки используйте `GET /api/v1/audio?folderId={id}`, а в корне библиотеки — `GET /api/v1/audio?folderId=null`.

### Создание дочерней папки

Отправьте `POST /api/v1/folders` с `Content-Type: application/json` и ID родителя.

```json
{
  "name": "Интервью",
  "parentId": "6de80c36-6c03-4a2e-8c03-57f8f1bf1b6a"
}
```

Ответ `201 Created` содержит один объект папки той же формы, что элементы массива выше. Чтобы создать папку в корне, передайте `"parentId": null` или опустите поле. Имя должно содержать от 1 до 100 символов и быть уникальным без учёта регистра среди папок с тем же родителем. Пустое имя, имя из одних пробельных символов или некорректный UUID дают `400`, отсутствующий или недоступный родитель — `404`, повтор имени — `409`.

### Переименование и удаление папки

Отправьте `PATCH /api/v1/folders/6de80c36-6c03-4a2e-8c03-57f8f1bf1b6b` с `Content-Type: application/json`.

```json
{"name":"Интервью с клиентами"}
```

Ответ `200 OK` содержит обновлённую папку. UUID, родитель и содержимое сохраняются.

```json
{
  "id": "6de80c36-6c03-4a2e-8c03-57f8f1bf1b6b",
  "name": "Интервью с клиентами",
  "parentId": "6de80c36-6c03-4a2e-8c03-57f8f1bf1b6a",
  "createdAt": "2026-11-18T09:00:00Z",
  "updatedAt": "2026-11-18T10:00:00Z"
}
```

`DELETE /api/v1/folders/6de80c36-6c03-4a2e-8c03-57f8f1bf1b6b` отправляется без тела. `204 No Content` означает, что папка удалена, а её файлы доступны в корне через `GET /api/v1/audio?folderId=null`. При наличии подпапок сервер отвечает `409`.

### Создание, переименование и удаление тега

Для создания отправьте `POST /api/v1/tags` с телом `{"name":"Важное"}`. Ответ `201 Created` содержит тег. Для переименования отправьте `PATCH /api/v1/tags/0fc4a6d0-00c8-4fed-81bb-2c9f0639525e` с `Content-Type: application/json`.

```json
{"name":"Срочное"}
```

Ответ `200 OK` содержит обновлённый тег. UUID и привязки тега сохраняются. `GET /api/v1/tags` возвращает массив объектов этой формы.

```json
{
  "id": "0fc4a6d0-00c8-4fed-81bb-2c9f0639525e",
  "name": "Срочное",
  "createdAt": "2026-11-18T08:00:00Z"
}
```

`DELETE /api/v1/tags/0fc4a6d0-00c8-4fed-81bb-2c9f0639525e` отправляется без тела. При `204 No Content` тег и его привязки удалены, а аудиофайлы остаются в библиотеке.

### Перемещение файлов и назначение тегов

Отправьте `PUT /api/v1/audio/{id}/folder` с UUID целевой папки. В одиночном и массовом запросе для корня используйте `"folderId": null` или опустите поле `folderId`. Ответ одиночного запроса `200` содержит обновлённый `AudioFile`.

```json
{"folderId":"6de80c36-6c03-4a2e-8c03-57f8f1bf1b6b"}
```

Пример тела для `PUT /api/v1/audio/folder`. Ответ `200` содержит массив обновлённых `AudioFile`.

```json
{
  "audioIds": ["7747f2c4-c6c0-4b48-9e80-724bb8a85938"],
  "folderId": null
}
```

Пример тела для `PUT /api/v1/audio/{id}/tags`. Для снятия всех тегов с файла отправьте `{"tagIds":[]}`. Ответ `200` содержит обновлённый `AudioFile`.

```json
{"tagIds":["0fc4a6d0-00c8-4fed-81bb-2c9f0639525e"]}
```

Пример массового перемещения из браузера.

```ts
export async function moveAudioBatch(
  audioIds: string[],
  folderId: string | null,
): Promise<AudioFile[]> {
  const response = await fetch("http://localhost:8081/api/v1/audio/folder", {
    method: "PUT",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ audioIds, folderId }),
  });
  if (!response.ok) throw new Error(`audio/folder: ${response.status}`);
  return response.json();
}
```

При успешном изменении папки или тегов обновите карточку и затронутые списки. После `DELETE` пропустите разбор JSON, поскольку `204` приходит без тела.

## Ошибки

Frontend должен в первую очередь обрабатывать HTTP status; стабильная JSON-схема тела ошибки пока не является частью контракта.

| Status | Действие frontend |
| --- | --- |
| `400` | показать ошибку валидации запроса |
| `401` | очистить локального пользователя и предложить login |
| `404` | объект отсутствует или недоступен текущему пользователю |
| `409` | конфликт имени, папка содержит подпапки или результат ещё не готов |
| `413` | файл или весь multipart-запрос превышает лимит бэкенда |
| `415` | неподдерживаемый `Content-Type` |
| `416` | проверьте диапазон исходного аудио и размер файла из `Content-Range` |
| `502` | ML-сервис недоступен; можно предложить повторить позже |
| `503` | circuit breaker временно остановил обращения к ML-сервису |

## CORS

Для cookie-flow origin frontend должен входить в `CORS_ALLOWED_ORIGINS`; wildcard с credentials не поддерживается. Во всех `fetch` используйте `credentials: "include"`.

Origin включает схему, хост и порт, например `http://localhost:3000`. Для разрешённых origin доступны заголовки `Accept-Ranges`, `Content-Range` и `Content-Disposition`.

