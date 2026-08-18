package com.example.wiki.ingest;

import com.example.wiki.config.AppProperties;
import com.example.wiki.index.IndexService;
import com.example.wiki.model.ImportReport;
import com.example.wiki.model.IndexStats;
import com.example.wiki.model.WikiPage;
import com.example.wiki.source.ConfluenceExportSource;
import com.example.wiki.source.DocumentSource;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Только оркестрация пайплайна переиндексации: выбрать источник, отдать страницы в IndexService,
 * собрать отчёт. Текущее состояние индексации — в IngestStatus.
 */
@Service
@RequiredArgsConstructor
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    private final List<DocumentSource> sources;
    private final IndexService indexService;
    private final IngestStatus status;
    private final AppProperties props;

    @Async
    public void reindex() {
        reindexWithSource(props.getSource().getType());
    }

    @Async
    public void reindexWithSource(String sourceType) {
        status.markIndexing(sourceType);
        log.info("Начало переиндексации из источника: {}", sourceType);

        DocumentSource source = findSource(sourceType);
        if (source == null) {
            log.error("Источник '{}' не найден", sourceType);
            status.markError();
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
            int skipped = pages.size() - indexed;
            ImportReport report = new ImportReport(pages.size(), indexed, skipped, skipReasons);
            log.info("Переиндексация завершена: {}", report);

            // Полный провал (IndexService уже отказался стирать прежний рабочий индекс) не должен
            // рапортовать READY с нулевым контентом поверх метаданных всё ещё рабочего индекса —
            // иначе /api/index/stats будет врать про источник, которого реально уже нет.
            if (indexed == 0 && !validPages.isEmpty()) {
                status.markError();
            } else {
                status.markReady(sourceType, indexed, report);
            }
        } catch (Exception e) {
            log.error("Ошибка переиндексации: {}", e.getMessage(), e);
            status.markError();
        }
    }

    public IndexStats getStats() {
        return status.snapshot();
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
