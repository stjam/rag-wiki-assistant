# RAG Wiki Assistant

Ассистент по базе знаний (Confluence / markdown-вики) на базе Java + Spring Boot + LangChain4j + Ollama. Работает полностью **on-premise** — данные не покидают ваш контур.

## Быстрый старт

**Требования:** Docker, Docker Compose, ≥8 ГБ RAM (под 7B-модель).

```bash
./setup.sh
```

Скрипт:
1. Запустит Ollama.
2. Загрузит модели `qwen2.5:7b-instruct` и `bge-m3` (один раз, ~6 ГБ).
3. Соберёт и запустит приложение.

Откройте **http://localhost:8080** и задайте вопрос по демо-вики.

## Что внутри демо

Комплектная вики (~6 страниц) на русском:
- Процесс релиза и откат релиза
- Политика отпусков
- Дежурства on-call
- Онбординг
- Реагирование на инциденты

## Подключить реальный Confluence

### Через переменные окружения (рекомендуется)

```bash
CONFLUENCE_URL=https://your.atlassian.net \
CONFLUENCE_AUTH=basic \
CONFLUENCE_TOKEN=your-email@company.com:your-api-token \
CONFLUENCE_SPACES=SPACE1,SPACE2 \
SOURCE_TYPE=confluence \
docker compose up -d app
```

Для Confluence Server/Data Center:
```bash
CONFLUENCE_AUTH=pat \
CONFLUENCE_TOKEN=your-personal-access-token \
```

### Через Web UI

Откройте http://localhost:8080 → «Подключить Confluence», заполните форму.

## Загрузить HTML-экспорт (офлайн/air-gapped)

Экспортируйте пространство в Confluence (Space → Export → HTML), загрузите zip-файл через UI (вкладка «Загрузить HTML-экспорт») или поместите в `data/` и укажите `SOURCE_TYPE=export`.

## Сменить модель

```bash
CHAT_MODEL=llama3.2:3b EMBED_MODEL=nomic-embed-text docker compose up -d app
```

Убедитесь, что модель уже загружена в Ollama (`docker compose exec ollama ollama pull <model>`).

## Остановить

```bash
docker compose down
```

## Архитектура

Классический RAG:
```
Источник → Jsoup-очистка → Чанкинг → bge-m3 эмбеддинги → InMemoryEmbeddingStore
Вопрос → bge-m3 → top-6 чанков → qwen2.5 → Ответ + источники
```

## Параметры

Всё крутится через переменные окружения (`docker compose up -d app` с `VAR=... `) или напрямую
в `app/src/main/resources/application.yml`. Подбирать `top-k`/`min-score`/`mmr-lambda` удобнее
всего вживую через `/api/index/search` — см. раздел «Отладка и тюнинг индекса» ниже.

| Параметр | Переменная окружения | По умолчанию | Что делает |
|---|---|---|---|
| `chunk-size` | `CHUNK_SIZE` | `800` | Размер чанка в символах. Слишком большой — в чанк попадает несколько тем сразу и релевантность поиска падает; слишком маленький — чанк теряет контекст (обрывок без заголовка/списка целиком). |
| `chunk-overlap` | `CHUNK_OVERLAP` | `100` | Нахлёст между соседними чанками — чтобы мысль не резалась ровно на границе. |
| `top-k` | `TOP_K` | `6` | Сколько чанков после MMR-переранжирования уходит в промпт модели. |
| `min-score` | `MIN_SCORE` | `0.5` | Порог [косинусного сходства](https://en.wikipedia.org/wiki/Cosine_similarity) — чанки хуже этого score в выдачу не попадают, отсекает нерелевантный шум вместо того, чтобы натягивать первое попавшееся на вопрос. |
| `mmr-lambda` | `MMR_LAMBDA` | `0.7` | Баланс MMR-переранжирования между релевантностью и разнообразием: ближе к `1` — чистая релевантность (топ легко забивается дублями одной длинной страницы), ближе к `0` — больше разнообразия источников. |
| `chat-model` | `CHAT_MODEL` | `qwen2.5:7b-instruct` | Модель Ollama для генерации ответа. |
| `embedding-model` | `EMBED_MODEL` | `bge-m3` | Модель Ollama для построения эмбеддингов чанков и вопроса — должна быть одной и той же для обоих, иначе векторы несравнимы. |
| `temperature` | `CHAT_TEMPERATURE` | `0.2` | "Креативность" генерации. Для ассистента по базе знаний, где важна точность цитирования, а не выдумывание — держим низко. |
| `store-type` | `INDEX_STORE_TYPE` | `file` | Бэкенд векторного стора: `file` (`InMemoryEmbeddingStore`, живёт в памяти процесса) или `postgres` (`PgVectorEmbeddingStore`). При любом бэкенде индекс строится заново при каждом старте приложения — простое решение без отдельной логики восстановления. |
| `postgres.dimension` | `PGVECTOR_DIMENSION` | `1024` | Только для `store-type=postgres` — размерность колонки вектора в таблице Postgres, должна совпадать с выходной размерностью `embedding-model` (у `bge-m3` это 1024). При `store-type=file` не используется: `InMemoryEmbeddingStore` не требует размерность заранее, берёт её из того, что вернула модель. |

## REST API

| Метод | Путь | Описание |
|---|---|---|
| GET | /api/health | Статус приложения, доступность Ollama |
| GET | /api/index/stats | Статистика индекса (страницы/чанки/источник/статус) |
| GET | /api/index/chunks | Список чанков в индексе как есть, без поиска — см. ниже |
| GET | /api/index/search | Поиск по индексу с оценками, без похода в LLM — см. ниже |
| POST | /api/index/reindex | Переиндексировать из текущего источника (асинхронно) |
| POST | /api/chat | Задать вопрос, ответ целиком |
| POST | /api/chat/stream | Задать вопрос, ответ потоком (SSE: `sources` → `token`* → `done`) |
| POST | /api/source/confluence | Подключить Confluence (тестирует соединение, затем переиндексирует) |
| POST | /api/source/upload-export | Загрузить zip/html-экспорт Confluence, переиндексировать |

### Отладка и тюнинг индекса

Эти два эндпоинта не ходят в LLM — показывают ровно то, что реально лежит в векторном сторе
и что найдёт retrieval, чтобы подбирать `chunk-size`/`top-k`/`min-score` на реальных данных, а не
угадывать по логам. То же самое доступно в UI — свёрнутая панель «Отладка: чанки и поиск» в
сайдбаре.

**`GET /api/index/chunks`** — что лежит в индексе после чанкинга (без поиска).

| Параметр | По умолчанию | Описание |
|---|---|---|
| `offset` | `0` | С какого чанка начать |
| `limit` | `50` | Сколько вернуть (максимум 200) |

```bash
curl -s "localhost:8080/api/index/chunks?offset=0&limit=5" | jq
```
```json
[{"pageId":"122912741","title":"Kafka","spaceKey":"ENG","textLength":612,"text":"# Общая информация\n..."}]
```

**`GET /api/index/search`** — тот же вызов, что уходит в промпт модели, но с оценками похожести
и без генерации ответа.

| Параметр | По умолчанию | Описание |
|---|---|---|
| `q` | — (обязателен) | Текст запроса |
| `topK` | `6` | Сколько чанков вернуть после MMR-переранжирования |
| `minScore` | `0.0` | Порог косинусного сходства, ниже которого чанк отбрасывается |

```bash
# -G --data-urlencode вместо ?q=... в строке: curl не кодирует кириллицу сам, а Tomcat
# по RFC 3986 отклоняет не-ASCII байты прямо в request line ("Invalid character found
# in the request target") — грабли, на которые легко наступить при копипасте из терминала.
curl -s -G "localhost:8080/api/index/search" \
  --data-urlencode "q=Как работать с Kafka" \
  --data-urlencode "topK=6" \
  --data-urlencode "minScore=0" | jq '.[0]'
```
```json
{"title":"Kafka","spaceKey":"ENG","score":0.850,"text":"Инструкции по работе с Kafka.\n\n..."}
```

Подробный разбор того, зачем эти эндпоинты нужны и как с их помощью тюнили `min-score`/`mmr-lambda`
на реальных данных — в [`docs/rag-internals-deep-dive.md`](docs/rag-internals-deep-dive.md).
