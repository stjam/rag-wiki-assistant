package com.example.wiki.retrieve;

import com.example.wiki.config.AppProperties;
import com.example.wiki.index.IndexService;
import com.example.wiki.model.Source;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);

    private final EmbeddingModel embeddingModel;
    private final IndexService indexService;
    private final AppProperties props;

    public RetrievalService(EmbeddingModel embeddingModel, IndexService indexService, AppProperties props) {
        this.embeddingModel = embeddingModel;
        this.indexService = indexService;
        this.props = props;
    }

    public RetrievalResult retrieve(String question) {
        var queryEmbedding = embeddingModel.embed(question).content();

        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(props.getIndex().getTopK())
                .build();

        List<EmbeddingMatch<TextSegment>> matches = indexService.getStore()
                .search(request)
                .matches();

        List<TextSegment> chunks = new ArrayList<>();
        Map<String, Source> sourcesMap = new LinkedHashMap<>();

        for (EmbeddingMatch<TextSegment> match : matches) {
            TextSegment segment = match.embedded();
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
}
