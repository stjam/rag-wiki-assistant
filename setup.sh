#!/usr/bin/env bash
set -e

echo "=== RAG Wiki Assistant Setup ==="
echo ""

docker compose up -d ollama
echo "Загружаю модели в Ollama (один раз, может занять несколько минут)…"
docker compose exec ollama ollama pull qwen2.5:7b-instruct
docker compose exec ollama ollama pull bge-m3
echo ""
echo "Собираю и запускаю приложение…"
docker compose up -d app
echo ""
echo "Готово → http://localhost:8080"
