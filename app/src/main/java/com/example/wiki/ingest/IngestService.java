package com.example.wiki.ingest;

import com.example.wiki.config.AppProperties;
import com.example.wiki.index.IndexService;
import com.example.wiki.model.ImportReport;
import com.example.wiki.model.IndexStats;
import com.example.wiki.model.WikiPage;
import com.example.wiki.source.ConfluenceExportSource;
import com.example.wiki.source.DocumentSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    private final List<DocumentSource> sources;
    private final IndexService indexService;
    private final AppProperties props;

    private final AtomicReference<String> statusRef = new AtomicReference<>("IDLE");
    private final AtomicInteger pageCountRef = new AtomicInteger(0);
    private final AtomicReference<String> activeSourceRef = new AtomicReference<>("markdown");
    private final AtomicReference<ImportReport> lastReportRef = new AtomicReference<>(null);

    public IngestService(List<DocumentSource> sources, IndexService indexService, AppProperties props) {
        this.sources = sources;
        this.indexService = indexService;
        this.props = props;
    }

    @Async
    public void reindex() {
        reindexWithSource(props.getSource().getType());
    }

    @Async
    public void reindexWithSource(String sourceType) {
        statusRef.set("INDEXING");
        activeSourceRef.set(sourceType);
        log.info("Начало переиндексации из источника: {}", sourceType);

        DocumentSource source = findSource(sourceType);
        if (source == null) {
            log.error("Источник '{}' не найден", sourceType);
            statusRef.set("ERROR");
            return;
        }

        try {
            List<WikiPage> pages = source.load();
            List<WikiPage> validPages = new ArrayList<>();
            List<String> skipReasons = new ArrayList<>();

            for (WikiPage page : pages) {
                if (page.content() == null || page.content().isBlank()) {
                    skipReasons.add("Пустая страница: " + page.title());
                } else {
                    validPages.add(page);
                }
            }

            IndexService.IndexResult result = indexService.indexPages(validPages);
            skipReasons.addAll(result.errors());

            int indexed = result.indexed();
            pageCountRef.set(indexed);

            int skipped = pages.size() - indexed;
            ImportReport report = new ImportReport(pages.size(), indexed, skipped, skipReasons);
            lastReportRef.set(report);
            statusRef.set("READY");
            log.info("Переиндексация завершена: {}", report);
        } catch (Exception e) {
            log.error("Ошибка переиндексации: {}", e.getMessage(), e);
            statusRef.set("ERROR");
        }
    }

    public IndexStats getStats() {
        return new IndexStats(
                pageCountRef.get(),
                indexService.getChunkCount(),
                activeSourceRef.get(),
                statusRef.get(),
                lastReportRef.get()
        );
    }

    private DocumentSource findSource(String type) {
        return sources.stream()
                .filter(s -> s.name().equals(type))
                .findFirst()
                .orElse(null);
    }

    public ConfluenceExportSource getExportSource() {
        return (ConfluenceExportSource) findSource("export");
    }
}
