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

## REST API

| Метод | Путь | Описание |
|---|---|---|
| GET | /api/health | Статус приложения |
| GET | /api/index/stats | Статистика индекса |
| POST | /api/index/reindex | Переиндексировать |
| POST | /api/chat | Задать вопрос |
| POST | /api/source/confluence | Подключить Confluence |
| POST | /api/source/upload-export | Загрузить HTML-экспорт |
