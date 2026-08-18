package com.example.wiki.source;

import com.example.wiki.model.WikiPage;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
public class ConfluenceExportSource implements DocumentSource {

    private static final Logger log = LoggerFactory.getLogger(ConfluenceExportSource.class);

    private volatile Path exportPath;

    public void setExportPath(Path path) {
        this.exportPath = path;
    }

    @Override
    public String name() {
        return "export";
    }

    @Override
    public List<WikiPage> load() {
        if (exportPath == null) {
            log.warn("Путь к экспорту Confluence не задан");
            return List.of();
        }
        if (exportPath.toString().endsWith(".zip")) {
            return loadFromZip(exportPath.toFile());
        }
        return loadFromFolder(exportPath);
    }

    private List<WikiPage> loadFromFolder(Path folder) {
        List<WikiPage> pages = new ArrayList<>();
        try (var stream = Files.walk(folder)) {
            stream.filter(p -> p.toString().endsWith(".html"))
                    .forEach(path -> {
                        WikiPage page = parseHtmlFile(path.toFile());
                        if (page != null) pages.add(page);
                    });
        } catch (IOException e) {
            log.error("Ошибка при чтении папки экспорта {}: {}", folder, e.getMessage());
        }
        log.info("ConfluenceExportSource: загружено {} страниц из {}", pages.size(), folder);
        return pages;
    }

    private List<WikiPage> loadFromZip(File zipFile) {
        List<WikiPage> pages = new ArrayList<>();
        try {
            Path tempDir = Files.createTempDirectory("confluence-export-");
            try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (!entry.isDirectory() && entry.getName().endsWith(".html")) {
                        Path outPath = safeResolve(tempDir, entry.getName());
                        Files.createDirectories(outPath.getParent());
                        Files.copy(zis, outPath);
                    }
                    zis.closeEntry();
                }
            }
            pages = loadFromFolder(tempDir);
        } catch (IOException e) {
            log.error("Ошибка при разархивировании {}: {}", zipFile, e.getMessage());
        }
        return pages;
    }

    /**
     * Zip Slip: имя записи в zip-архиве ("../../../etc/cron.d/x" и т.п.) может вывести
     * resolve() за пределы tempDir и перезаписать произвольный файл на диске. Архив приходит
     * от пользователя через /api/source/upload-export, так что имени записи доверять нельзя —
     * нормализуем итоговый путь и проверяем, что он остался внутри tempDir.
     */
    Path safeResolve(Path tempDir, String entryName) throws IOException {
        Path resolved = tempDir.resolve(entryName).normalize();
        if (!resolved.startsWith(tempDir)) {
            throw new IOException("Небезопасный путь внутри архива: " + entryName);
        }
        return resolved;
    }

    private WikiPage parseHtmlFile(File file) {
        try {
            Document doc = Jsoup.parse(file, "UTF-8");
            String title = extractTitle(doc);
            String text = extractText(doc);
            if (text.isBlank()) return null;

            String id = UUID.nameUUIDFromBytes(file.getAbsolutePath().getBytes()).toString();
            String url = file.toURI().toString();

            return new WikiPage(id, title, "export", url, Instant.ofEpochMilli(file.lastModified()), text);
        } catch (IOException e) {
            log.warn("Не удалось разобрать HTML-файл {}: {}", file, e.getMessage());
            return null;
        }
    }

    private String extractTitle(Document doc) {
        Element h1 = doc.selectFirst("h1");
        if (h1 != null && !h1.text().isBlank()) return h1.text();
        String title = doc.title();
        return title.isBlank() ? "Без названия" : title;
    }

    private String extractText(Document doc) {
        Element mainContent = doc.selectFirst("#main-content");
        if (mainContent != null) return HtmlToText.fromHtml(mainContent.outerHtml());
        Element body = doc.body();
        return body != null ? HtmlToText.fromHtml(body.outerHtml()) : "";
    }
}
