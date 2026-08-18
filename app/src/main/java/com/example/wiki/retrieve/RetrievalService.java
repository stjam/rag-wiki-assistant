package com.example.wiki.retrieve;

import com.example.wiki.config.AppProperties;
import com.example.wiki.index.IndexService;
import com.example.wiki.model.Source;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);

    /** Сколько кандидатов брать из векторного поиска до MMR-переранжирования (topK * этот коэффициент). */
    private static final int CANDIDATE_POOL_MULTIPLIER = 4;

    private final EmbeddingModel embeddingModel;
    private final IndexService indexService;
    private final AppProperties props;

    /** Продовый путь: top-K с настройками из application.yml, используется в чате. */
    public RetrievalResult retrieve(String question) {
        List<ScoredChunk> scored = search(question, props.getIndex().getTopK(), props.getIndex().getMinScore());

        List<TextSegment> chunks = new ArrayList<>();
        Map<String, Source> sourcesMap = new LinkedHashMap<>();

        for (ScoredChunk sc : scored) {
            TextSegment segment = sc.segment();
            chunks.add(segment);

            String pageId = segment.metadata().getString("pageId");
            if (pageId != null && !sourcesMap.containsKey(pageId)) {
                String title = segment.metadata().getString("title");
                String url = segment.metadata().getString("url");
                sourcesMap.put(pageId, new Source(title != null ? title : "Без названия",
                        url != null ? url : ""));
            }
        }

        log.debug("Retrieval для '{}': найдено {} чанков, {} источников",
                question, chunks.size(), sourcesMap.size());
        return new RetrievalResult(chunks, new ArrayList<>(sourcesMap.values()));
    }

    /**
     * Отладочный путь: те же самые чанки, что уйдут в промпт, но с сохранёнными оценками
     * похожести — чтобы можно было руками посмотреть, что именно и с каким score находит поиск,
     * не гоняя вопрос через LLM. Позволяет подбирать topK/minScore на реальных данных.
     */
    public List<ScoredChunk> search(String question, int topK, double minScore) {
        Embedding queryEmbedding = embeddingModel.embed(question).content();

        int candidatePool = Math.max(topK * CANDIDATE_POOL_MULTIPLIER, topK + 10);
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(candidatePool)
                .minScore(minScore)
                .build();

        List<EmbeddingMatch<TextSegment>> candidates = indexService.getStore()
                .search(request)
                .matches();

        List<EmbeddingMatch<TextSegment>> selected = mmrRerank(candidates, topK, props.getIndex().getMmrLambda());

        return selected.stream()
                .map(m -> new ScoredChunk(m.embedded(), m.score()))
                .toList();
    }

    /**
     * Maximal Marginal Relevance: жадно выбираем чанки так, чтобы они были одновременно
     * релевантны вопросу (score от векторного поиска) и не дублировали уже выбранные —
     * иначе топ-K легко "забивается" 4-5 соседними чанками одной и той же страницы.
     * lambda=1.0 — чистая релевантность (как раньше), lambda=0.0 — максимальное разнообразие.
     */
    private List<EmbeddingMatch<TextSegment>> mmrRerank(List<EmbeddingMatch<TextSegment>> candidates,
                                                          int topK, double lambda) {
        if (candidates.size() <= topK) {
            return candidates;
        }

        List<EmbeddingMatch<TextSegment>> remaining = new ArrayList<>(candidates);
        List<EmbeddingMatch<TextSegment>> selected = new ArrayList<>();

        while (!remaining.isEmpty() && selected.size() < topK) {
            EmbeddingMatch<TextSegment> best = null;
            double bestValue = Double.NEGATIVE_INFINITY;

            for (EmbeddingMatch<TextSegment> candidate : remaining) {
                double relevance = candidate.score();
                double maxSimilarityToSelected = 0.0;
                for (EmbeddingMatch<TextSegment> already : selected) {
                    double sim = cosineSimilarity(candidate.embedding().vector(), already.embedding().vector());
                    maxSimilarityToSelected = Math.max(maxSimilarityToSelected, sim);
                }
                double mmrValue = lambda * relevance - (1 - lambda) * maxSimilarityToSelected;
                if (mmrValue > bestValue) {
                    bestValue = mmrValue;
                    best = candidate;
                }
            }

            selected.add(best);
            remaining.remove(best);
        }

        return selected;
    }

    private double cosineSimilarity(float[] a, float[] b) {
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    public record ScoredChunk(TextSegment segment, double score) {}
}
