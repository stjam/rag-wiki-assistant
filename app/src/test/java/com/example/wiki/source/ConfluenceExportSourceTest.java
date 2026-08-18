package com.example.wiki.source;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Загруженный пользователем zip-экспорт (POST /api/source/upload-export) не должен уметь
 * писать файлы за пределами временной директории распаковки — классический Zip Slip.
 */
class ConfluenceExportSourceTest {

    private final ConfluenceExportSource source = new ConfluenceExportSource();

    @Test
    void rejectsEntryThatEscapesTempDirViaParentReferences() throws IOException {
        Path tempDir = Files.createTempDirectory("test-export-");

        assertThatThrownBy(() -> source.safeResolve(tempDir, "../../../../etc/cron.d/evil"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void allowsOrdinaryNestedEntry() throws IOException {
        Path tempDir = Files.createTempDirectory("test-export-");

        Path resolved = source.safeResolve(tempDir, "pages/space/page.html");

        assertThat(resolved.normalize()).isEqualTo(tempDir.resolve("pages/space/page.html").normalize());
    }
}
