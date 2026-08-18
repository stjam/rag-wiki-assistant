#!/usr/bin/env bash
set -e

echo "=== RAG Wiki Assistant Setup ==="
echo ""

build_app() {
    echo "Собираю приложение (Maven)…"
    (cd "$(dirname "$0")/app" && mvn package -DskipTests -q)
    echo "  ✓ Jar собран"
    echo ""
}

CHAT_MODEL="${CHAT_MODEL:-qwen2.5:7b-instruct}"
EMBED_MODEL="${EMBED_MODEL:-bge-m3}"

# Определяем, где Ollama — локально или Docker
if curl -sf http://localhost:11434/api/tags > /dev/null 2>&1; then
    echo "✓ Ollama уже запущена локально (http://localhost:11434)"
    echo "  Используем нативную Ollama вместо Docker-контейнера."
    echo ""

    echo "Проверяю наличие моделей…"
    INSTALLED=$(curl -sf http://localhost:11434/api/tags | grep -o '"name":"[^"]*"' | cut -d'"' -f4)

    if ! echo "$INSTALLED" | grep -q "^${CHAT_MODEL}$"; then
        echo "  Загружаю чат-модель: $CHAT_MODEL"
        ollama pull "$CHAT_MODEL"
    else
        echo "  ✓ Чат-модель $CHAT_MODEL уже загружена"
    fi

    if ! echo "$INSTALLED" | grep -q "^${EMBED_MODEL}$"; then
        echo "  Загружаю embedding-модель: $EMBED_MODEL"
        ollama pull "$EMBED_MODEL"
    else
        echo "  ✓ Embedding-модель $EMBED_MODEL уже загружена"
    fi

    echo ""
    build_app
    echo "Запускаю приложение…"
    OLLAMA_URL="http://host.docker.internal:11434" \
    CHAT_MODEL="$CHAT_MODEL" \
    EMBED_MODEL="$EMBED_MODEL" \
    docker compose up -d --build app

else
    echo "Ollama не обнаружена локально — запускаю в Docker."
    echo ""

    docker compose --profile docker-ollama up -d ollama
    echo "Загружаю модели в Ollama (один раз, может занять несколько минут)…"
    docker compose exec ollama ollama pull "$CHAT_MODEL"
    docker compose exec ollama ollama pull "$EMBED_MODEL"

    echo ""
    build_app
    echo "Запускаю приложение…"
    docker compose --profile docker-ollama up -d --build app
fi

echo ""
echo "Готово → http://localhost:8080"
