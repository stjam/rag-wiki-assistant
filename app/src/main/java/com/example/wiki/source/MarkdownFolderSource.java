package com.example.wiki.source;

import com.example.wiki.config.AppProperties;
import com.example.wiki.model.WikiPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class MarkdownFolderSource implements DocumentSource {

    private static final Logger log = LoggerFactory.getLogger(MarkdownFolderSource.class);
    private final AppProperties props;

    public MarkdownFolderSource(AppProperties props) {
        this.props = props;
    }

    @Override
    public String name() {
        return "markdown";
    }

    @Override
    public List<WikiPage> load() {
        Path folder = Paths.get(props.getSource().getMarkdownPath());
        List<WikiPage> pages = new ArrayList<>();

        if (!Files.isDirectory(folder)) {
            log.warn("Папка с markdown-файлами не найдена: {}", folder);
            return pages;
        }

        try (var stream = Files.walk(folder)) {
            stream.filter(p -> p.toString().endsWith(".md"))
                    .forEach(path -> {
                        try {
                            String content = Files.readString(path);
                            String title = extractTitle(content, path);
                            String id = UUID.nameUUIDFromBytes(path.toString().getBytes()).toString();
                            String url = path.toAbsolutePath().toUri().toString();
                            Instant modified = Files.getLastModifiedTime(path).toInstant();

                            pages.add(new WikiPage(id, title, "demo", url, modified, content));
                        } catch (IOException e) {
                            log.warn("Не удалось прочитать файл {}: {}", path, e.getMessage());
                        }
                    });
        } catch (IOException e) {
            log.error("Ошибка при чтении папки {}: {}", folder, e.getMessage());
        }

        log.info("MarkdownFolderSource: загружено {} страниц из {}", pages.size(), folder);
        return pages;
    }

    private String extractTitle(String content, Path path) {
        for (String line : content.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# ")) {
                return trimmed.substring(2).trim();
            }
        }
        String filename = path.getFileName().toString();
        return filename.substring(0, filename.lastIndexOf('.'));
    }
}
