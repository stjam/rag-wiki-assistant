package com.example.wiki.api;

import com.example.wiki.ingest.IngestService;
import com.example.wiki.model.IndexStats;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/index")
public class IndexController {

    private final IngestService ingestService;

    public IndexController(IngestService ingestService) {
        this.ingestService = ingestService;
    }

    @GetMapping("/stats")
    public IndexStats stats() {
        return ingestService.getStats();
    }

    @PostMapping("/reindex")
    public ResponseEntity<Map<String, String>> reindex() {
        ingestService.reindex();
        return ResponseEntity.accepted().body(Map.of("status", "INDEXING"));
    }
}
