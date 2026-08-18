package com.example.wiki.ingest;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
@RequiredArgsConstructor
public class StartupIngestRunner implements ApplicationRunner {

    private final IngestService ingestService;

    @Override
    public void run(ApplicationArguments args) {
        ingestService.reindex();
    }
}
