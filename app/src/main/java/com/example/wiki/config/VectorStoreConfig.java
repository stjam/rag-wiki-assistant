package com.example.wiki.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pgvector.DefaultMetadataStorageConfig;
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Выбор бэкенда векторного стора через app.index.store-type:
 *  - "file" (по умолчанию) — InMemoryEmbeddingStore, снапшот на диск в IndexService;
 *  - "postgres" — PgVectorEmbeddingStore, данные уже персистентны в БД, снапшот на диск не нужен.
 * Оба реализуют один и тот же EmbeddingStore&lt;TextSegment&gt;, поэтому IndexService/RetrievalService
 * работают с ними одинаково и не знают, какой бэкенд выбран.
 */
@Configuration
public class VectorStoreConfig {

    @Bean
    @ConditionalOnProperty(prefix = "app.index", name = "store-type", havingValue = "file", matchIfMissing = true)
    public EmbeddingStore<TextSegment> fileEmbeddingStore() {
        return new InMemoryEmbeddingStore<>();
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.index", name = "store-type", havingValue = "postgres")
    public EmbeddingStore<TextSegment> postgresEmbeddingStore(AppProperties props) {
        AppProperties.Postgres pg = props.getIndex().getPostgres();
        return PgVectorEmbeddingStore.builder()
                .host(pg.getHost())
                .port(pg.getPort())
                .database(pg.getDatabase())
                .user(pg.getUser())
                .password(pg.getPassword())
                .table(pg.getTable())
                .dimension(pg.getDimension())
                // useIndex=false: точный (exact) скан вместо IVFFlat. При IVFFlat индекс строится
                // сразу при создании таблицы, когда она ещё пустая — кластеризация получается
                // вырожденной, и последующий ANN-поиск может не находить реально существующие
                // строки (см. github.com/pgvector/pgvector#ivfflat, "Adding rows to an empty index").
                // Для масштаба вики (тысячи чанков) точный скан быстр и корректен всегда.
                .useIndex(false)
                .createTable(true)
                .dropTableFirst(false)
                .metadataStorageConfig(DefaultMetadataStorageConfig.defaultConfig())
                .build();
    }
}
