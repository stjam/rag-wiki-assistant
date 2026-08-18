package com.example.wiki.index;

import com.example.wiki.config.AppProperties;
import com.example.wiki.model.WikiPage;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Реальный инцидент: reindex, у которого упали ВСЕ страницы (например, Ollama временно
 * недоступна), не должен стирать рабочий индекс — иначе один неудачный запуск откатывает
 * приложение в пустое состояние, хотя источник вообще ни при чём.
 */
class IndexServiceTest {

    @Test
    void totalIndexingFailureDoesNotWipeOutPreviousWorkingIndex() {
        AppProperties props = new AppProperties();
        FlakyEmbeddingModel embeddingModel = new FlakyEmbeddingModel();
        IndexService indexService = new IndexService(embeddingModel, new InMemoryEmbeddingStore<>(), props);

        WikiPage page = new WikiPage("p1", "Отпуск", "demo", "file:///p1", Instant.now(),
                "Каждый сотрудник имеет право на 28 дней отпуска в год.");

        IndexService.IndexResult firstRun = indexService.indexPages(List.of(page));
        assertThat(firstRun.indexed()).isEqualTo(1);
        int chunksAfterSuccess = indexService.getChunkCount();
        assertThat(chunksAfterSuccess).isGreaterThan(0);

        embeddingModel.failNext = true;
        IndexService.IndexResult secondRun = indexService.indexPages(List.of(page));

        assertThat(secondRun.indexed()).isZero();
        assertThat(secondRun.errors()).isNotEmpty();
        assertThat(indexService.getChunkCount())
                .as("после полностью провалившегося reindex рабочий индекс должен остаться как был")
                .isEqualTo(chunksAfterSuccess);

        embeddingModel.failNext = false;
        assertThat(indexService.listChunks(0, 10)).isNotEmpty();
    }

    @Test
    void reindexingToActuallyEmptySourceStillClearsIndex() {
        AppProperties props = new AppProperties();
        IndexService indexService = new IndexService(new FlakyEmbeddingModel(), new InMemoryEmbeddingStore<>(), props);

        indexService.indexPages(List.of(new WikiPage("p1", "T", "demo", "url", Instant.now(), "текст")));
        assertThat(indexService.getChunkCount()).isGreaterThan(0);

        // Источник реально ничего не вернул (например, вики очистили) — это не сбой, а
        // легитимное новое состояние, индекс должен опустеть, а не сохранить старые данные.
        IndexService.IndexResult emptyRun = indexService.indexPages(List.of());

        assertThat(emptyRun.indexed()).isZero();
        assertThat(indexService.getChunkCount()).isZero();
    }

    private static class FlakyEmbeddingModel implements EmbeddingModel {
        volatile boolean failNext = false;

        @Override
        public Response<List<Embedding>> embedAll(List<TextSegment> textSegments) {
            if (failNext) {
                throw new RuntimeException("Ollama недоступна");
            }
            return Response.from(textSegments.stream().map(s -> new Embedding(new float[]{0.1f, 0.2f, 0.3f})).toList());
        }
    }
}
