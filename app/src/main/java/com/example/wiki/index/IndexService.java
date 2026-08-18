package com.example.wiki.index;

import com.example.wiki.config.AppProperties;
import com.example.wiki.model.WikiPage;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class IndexService {

    private static final Logger log = LoggerFactory.getLogger(IndexService.class);

    /** Сколько страниц эмбеддим одновременно. Ollama обычно всё равно сериализует инференс,
     *  но параллелизм прячет сетевые задержки и не мешает, если бэкенд эмбеддингов масштабируется. */
    private static final int EMBED_PARALLELISM = 4;

    private final EmbeddingModel embeddingModel;
    private final AppProperties props;

    /**
     * Тип бэкенда решается через Spring-бин (VectorStoreConfig): InMemoryEmbeddingStore для
     * file-режима или PgVectorEmbeddingStore для postgres-режима. IndexService работает только
     * через интерфейс EmbeddingStore и проверяет instanceof только там, где поведение реально
     * разное — атомарная подмена стора при реиндексации (replaceIndex).
     */
    private final AtomicReference<EmbeddingStore<TextSegment>> storeRef;
    private final AtomicInteger chunkCount = new AtomicInteger(0);

    public IndexService(EmbeddingModel embeddingModel,
                         EmbeddingStore<TextSegment> initialStore,
                         AppProperties props) {
        this.embeddingModel = embeddingModel;
        this.props = props;
        this.storeRef = new AtomicReference<>(initialStore);
    }

    public EmbeddingStore<TextSegment> getStore() {
        return storeRef.get();
    }

    public int getChunkCount() {
        return chunkCount.get();
    }

    public IndexResult indexPages(List<WikiPage> pages) {
        DocumentSplitter splitter = DocumentSplitters.recursive(
                props.getIndex().getChunkSize(), props.getIndex().getChunkOverlap());

        int parallelism = Math.max(1, Math.min(EMBED_PARALLELISM, pages.size()));
        ExecutorService executor = Executors.newFixedThreadPool(parallelism);
        try {
            List<Future<PageResult>> futures = new ArrayList<>();
            for (WikiPage page : pages) {
                futures.add(executor.submit(() -> embedPage(page, splitter)));
            }

            int indexed = 0;
            List<String> errors = new ArrayList<>();
            List<Embedding> allEmbeddings = new ArrayList<>();
            List<TextSegment> allSegments = new ArrayList<>();

            for (Future<PageResult> future : futures) {
                PageResult result;
                try {
                    result = future.get();
                } catch (Exception e) {
                    errors.add("Ошибка индексации: " + e.getMessage());
                    continue;
                }
                if (result.error() != null) {
                    errors.add(result.error());
                    continue;
                }
                allEmbeddings.addAll(result.embeddings());
                allSegments.addAll(result.segments());
                indexed++;
                log.debug("Проиндексирована страница '{}': {} чанков", result.pageTitle(), result.segments().size());
            }

            // Полный провал (например, Ollama временно недоступна и упали ВСЕ страницы) не должен
            // стирать рабочий индекс, который до этого нормально отвечал на запросы — иначе один
            // неудачный reindex откатывает приложение в пустое состояние без единой строчки контента.
            // Частичный провал (индексировалась часть страниц) — это нормальный исход обычного
            // reindex, тут подмена корректна: именно так источник выглядит сейчас.
            if (indexed == 0 && !pages.isEmpty()) {
                log.error("Переиндексация полностью провалилась: {} страниц, {} ошибок — прежний индекс сохранён без изменений",
                        pages.size(), errors.size());
            } else {
                replaceIndex(allEmbeddings, allSegments);
                chunkCount.set(allSegments.size());
            }
            log.info("Индексация завершена: {} страниц, {} чанков, {} ошибок", indexed, allSegments.size(), errors.size());
            return new IndexResult(indexed, errors);
        } finally {
            executor.shutdown();
        }
    }

    /**
     * Полная замена содержимого индекса. Для файлового стора строим новую InMemoryEmbeddingStore
     * и атомарно подменяем ссылку — старый индекс продолжает отвечать на запросы, пока идёт
     * переиндексация, простоя нет. Для постоянного стора (Postgres и т.п.) так не получится —
     * там просто чистим и заливаем заново поверх той же связи с БД.
     */
    private void replaceIndex(List<Embedding> embeddings, List<TextSegment> segments) {
        EmbeddingStore<TextSegment> current = storeRef.get();
        if (current instanceof InMemoryEmbeddingStore) {
            InMemoryEmbeddingStore<TextSegment> fresh = new InMemoryEmbeddingStore<>();
            if (!embeddings.isEmpty()) {
                fresh.addAll(embeddings, segments);
            }
            storeRef.set(fresh);
        } else {
            current.removeAll();
            if (!embeddings.isEmpty()) {
                current.addAll(embeddings, segments);
            }
        }
    }

    private PageResult embedPage(WikiPage page, DocumentSplitter splitter) {
        try {
            Document doc = Document.from(page.content(), buildMetadata(page));
            List<TextSegment> segments = splitter.split(doc);

            List<TextSegment> segmentsWithMeta = new ArrayList<>();
            for (TextSegment seg : segments) {
                segmentsWithMeta.add(TextSegment.from(seg.text(), buildMetadata(page)));
            }

            List<Embedding> embeddings = embeddingModel.embedAll(segmentsWithMeta).content();
            return new PageResult(page.title(), segmentsWithMeta, embeddings, null);
        } catch (Exception e) {
            return new PageResult(page.title(), List.of(), List.of(),
                    "Ошибка индексации '" + page.title() + "': " + e.getMessage());
        }
    }

    private Metadata buildMetadata(WikiPage page) {
        return new Metadata()
                .put("pageId", page.id())
                .put("title", page.title())
                .put("url", page.url())
                .put("spaceKey", page.spaceKey())
                .put("lastModified", page.lastModified().toString());
    }

    // --- Инспекция: посмотреть реальные чанки без похода в чат ---

    /**
     * EmbeddingStore не даёт списковый доступ к содержимому напрямую — только поиск.
     * Поэтому "листинг" делаем через поиск с заведомо широким minScore и maxResults = весь индекс:
     * так возвращаются все чанки, а не только релевантные конкретному запросу. Работает одинаково
     * для любого бэкенда.
     */
    public List<TextSegment> listChunks(int offset, int limit) {
        int total = chunkCount.get();
        if (total == 0) {
            return List.of();
        }
        // langchain4j отклоняет пустую/пробельную строку как аргумент embed(), поэтому
        // используем нейтральный непустой запрос — сам текст роли не играет, нужен только
        // валидный вектор той же размерности, что и у сохранённых чанков.
        Embedding dummyQuery = embeddingModel.embed("*").content();
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(dummyQuery)
                .maxResults(total)
                .minScore(0.0)
                .build();

        List<TextSegment> all = storeRef.get().search(request).matches().stream()
                .map(EmbeddingMatch::embedded)
                .toList();

        int from = Math.min(offset, all.size());
        int to = Math.min(from + Math.max(limit, 0), all.size());
        return all.subList(from, to);
    }

    private record PageResult(String pageTitle, List<TextSegment> segments, List<Embedding> embeddings, String error) {}

    public record IndexResult(int indexed, List<String> errors) {}
}
