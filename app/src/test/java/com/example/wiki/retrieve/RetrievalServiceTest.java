package com.example.wiki.retrieve;

import com.example.wiki.config.AppProperties;
import com.example.wiki.index.IndexService;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * MMR из статьи: без переранжирования top-K легко забивается 4-5 соседними чанками одной и той
 * же страницы. Здесь три кандидата с почти идентичным направлением вектора (одна "длинная"
 * страница) конкурируют с одним кандидатом из другой темы — и с MMR он должен пробиться в топ-2,
 * несмотря на более низкий чистый score похожести.
 */
@ExtendWith(MockitoExtension.class)
class RetrievalServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;
    @Mock
    private IndexService indexService;
    @Mock
    private EmbeddingStore<TextSegment> store;

    private RetrievalService retrievalService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getIndex().setMmrLambda(0.7);
        retrievalService = new RetrievalService(embeddingModel, indexService, props);

        when(embeddingModel.embed(anyString())).thenReturn(Response.from(new Embedding(new float[]{1, 0, 0})));
        when(indexService.getStore()).thenReturn(store);
    }

    @Test
    void mmrPrefersDiverseChunkOverNearDuplicateOfAlreadySelectedPage() {
        EmbeddingMatch<TextSegment> kafkaTop = match("kafka-page", "Как настроить kafkacat", 0.95f, 1f, 0f, 0f);
        EmbeddingMatch<TextSegment> kafkaNear1 = match("kafka-page", "Ещё абзац про kafkacat", 0.93f, 0.99f, 0.14f, 0f);
        EmbeddingMatch<TextSegment> kafkaNear2 = match("kafka-page", "И ещё абзац про kafkacat", 0.90f, 0.98f, 0.20f, 0f);
        EmbeddingMatch<TextSegment> alertingPage = match("alerting-page", "Настройка алертинга", 0.85f, 0f, 1f, 0f);

        when(store.search(any())).thenReturn(new EmbeddingSearchResult<>(
                List.of(kafkaTop, kafkaNear1, kafkaNear2, alertingPage)));

        List<RetrievalService.ScoredChunk> top2 = retrievalService.search("вопрос", 2, 0.0);

        assertThat(top2).hasSize(2);
        assertThat(top2.get(0).segment().text()).isEqualTo("Как настроить kafkacat");
        assertThat(top2.get(1).segment().text()).isEqualTo("Настройка алертинга");
        assertThat(top2.stream().map(sc -> sc.segment().metadata().getString("pageId")).distinct())
                .as("топ-2 должен покрывать 2 разные страницы, а не дублировать одну")
                .hasSize(2);
    }

    @Test
    void fallsBackToPlainRankingWhenCandidatePoolFitsInTopK() {
        EmbeddingMatch<TextSegment> only = match("page", "Единственный чанк", 0.8f, 1f, 0f, 0f);
        when(store.search(any())).thenReturn(new EmbeddingSearchResult<>(List.of(only)));

        List<RetrievalService.ScoredChunk> result = retrievalService.search("вопрос", 6, 0.0);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).score()).isCloseTo(0.8, within(1e-6));
    }

    private EmbeddingMatch<TextSegment> match(String pageId, String text, float score, float x, float y, float z) {
        TextSegment segment = TextSegment.from(text, new Metadata().put("pageId", pageId).put("title", pageId));
        return new EmbeddingMatch<>((double) score, pageId + "-" + text.hashCode(), new Embedding(new float[]{x, y, z}), segment);
    }
}
