package com.example.wiki.api;

import com.example.wiki.api.dto.SourceConfig;
import com.example.wiki.ingest.IngestService;
import com.example.wiki.model.ImportReport;
import com.example.wiki.source.ConfluenceApiSource;
import com.example.wiki.source.ConfluenceExportSource;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/source")
@RequiredArgsConstructor
public class SourceController {

    private static final Logger log = LoggerFactory.getLogger(SourceController.class);

    private final IngestService ingestService;
    private final ConfluenceApiSource confluenceApiSource;

    @PostMapping("/confluence")
    public ResponseEntity<Map<String, String>> connectConfluence(@RequestBody SourceConfig config) {
        try {
            confluenceApiSource.testConnection(config.baseUrl(), config.authType(), config.credential());
            confluenceApiSource.configure(config.baseUrl(), config.authType(), config.credential(), config.spaceKeys(), config.serverType());
            ingestService.reindexWithSource("confluence");
            return ResponseEntity.accepted().body(Map.of("status", "INDEXING", "message", "Подключение успешно, переиндексация запущена"));
        } catch (Exception e) {
            log.error("Ошибка подключения к Confluence: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/upload-export")
    public ResponseEntity<?> uploadExport(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Файл не загружен"));
        }
        try {
            Path tempDir = Files.createTempDirectory("confluence-export-upload-");
            String filename = Path.of(Optional.ofNullable(file.getOriginalFilename()).orElse("export.zip"))
                    .getFileName().toString();
            Path savedFile = tempDir.resolve(filename).normalize();
            if (!savedFile.startsWith(tempDir) || filename.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Недопустимое имя файла"));
            }
            file.transferTo(savedFile);

            ConfluenceExportSource exportSource = ingestService.getExportSource();
            exportSource.setExportPath(savedFile);
            ingestService.reindexWithSource("export");

            return ResponseEntity.accepted().body(Map.of(
                    "status", "INDEXING",
                    "message", "Файл загружен, переиндексация запущена"
            ));
        } catch (IOException e) {
            log.error("Ошибка при загрузке экспорта: {}", e.getMessage());
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }
}
