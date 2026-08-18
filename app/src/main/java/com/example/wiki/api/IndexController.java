package com.example.wiki.api;

import com.example.wiki.api.dto.ChunkInfo;
import com.example.wiki.api.dto.ChunkSearchResult;
import com.example.wiki.index.IndexService;
import com.example.wiki.ingest.IngestService;
import com.example.wiki.model.IndexStats;
import com.example.wiki.retrieve.RetrievalService;
import dev.langchain4j.data.segment.TextSegment;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/index")
@RequiredArgsConstructor
public class IndexController {

    private final IngestService ingestService;
    private final IndexService indexService;
    private final RetrievalService retrievalService;

    @GetMapping("/stats")
    public IndexStats stats() {
        return ingestService.getStats();
    }

    @PostMapping("/reindex")
    public ResponseEntity<Map<String, String>> reindex() {
        ingestService.reindex();
        return ResponseEntity.accepted().body(Map.of("status", "INDEXING"));
    }

    /**
     * "Пощупать" реальный индекс: что именно лежит в векторном сторе после чанкинга.
     * Полезно, чтобы проверить chunk-size/overlap на живых данных, а не гадать по логам.
     */
    @GetMapping("/chunks")
    public List<ChunkInfo> chunks(@RequestParam(defaultValue = "0") int offset,
                                   @RequestParam(defaultValue = "50") int limit) {
        List<TextSegment> segments = indexService.listChunks(offset, Math.min(limit, 200));
        return segments.stream()
                .map(seg -> new ChunkInfo(
                        seg.metadata().getString("pageId"),
                        seg.metadata().getString("title"),
                        seg.metadata().getString("url"),
                        seg.metadata().getString("spaceKey"),
                        seg.text().length(),
                        seg.text()))
                .toList();
    }

    /**
     * Тот же поиск, что уходит в промпт модели, но без похода в LLM — сразу с оценками
     * похожести. Меняя q/topK/minScore, видно, что реально найдётся, и можно на глаз
     * подобрать пороги вместо того, чтобы тюнить их вслепую через application.yml.
     */
    @GetMapping("/search")
    public List<ChunkSearchResult> search(@RequestParam String q,
                                           @RequestParam(defaultValue = "6") int topK,
                                           @RequestParam(defaultValue = "0.0") double minScore) {
        return retrievalService.search(q, topK, minScore).stream()
                .map(sc -> new ChunkSearchResult(
                        sc.segment().metadata().getString("title"),
                        sc.segment().metadata().getString("url"),
                        sc.segment().metadata().getString("spaceKey"),
                        sc.score(),
                        sc.segment().text()))
                .toList();
    }
}
