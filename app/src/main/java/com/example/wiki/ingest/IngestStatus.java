package com.example.wiki.ingest;

import com.example.wiki.index.IndexService;
import com.example.wiki.model.ImportReport;
import com.example.wiki.model.IndexStats;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Состояние текущего/последнего запуска индексации (IDLE/INDEXING/READY/ERROR, сколько страниц
 * и чанков, последний отчёт). Выделено из IngestService, чтобы оркестрация пайплайна (какой
 * источник дёрнуть, что с ним сделать) не была свалена в один класс со статусом — это разные
 * обязанности, которые раньше жили вместе просто потому, что исторически дописывались в одно место.
 */
@Service
@RequiredArgsConstructor
public class IngestStatus {

    private final IndexService indexService;

    private final AtomicReference<String> statusRef = new AtomicReference<>("IDLE");
    private final AtomicInteger pageCountRef = new AtomicInteger(0);
    private final AtomicReference<String> activeSourceRef = new AtomicReference<>("markdown");
    private final AtomicReference<ImportReport> lastReportRef = new AtomicReference<>(null);

    public void markIndexing(String sourceType) {
        statusRef.set("INDEXING");
        activeSourceRef.set(sourceType);
    }

    public void markError() {
        statusRef.set("ERROR");
    }

    public void markReady(String sourceType, int pageCount, ImportReport report) {
        activeSourceRef.set(sourceType);
        pageCountRef.set(pageCount);
        lastReportRef.set(report);
        statusRef.set("READY");
    }

    public IndexStats snapshot() {
        return new IndexStats(
                pageCountRef.get(),
                indexService.getChunkCount(),
                activeSourceRef.get(),
                statusRef.get(),
                lastReportRef.get()
        );
    }
}
