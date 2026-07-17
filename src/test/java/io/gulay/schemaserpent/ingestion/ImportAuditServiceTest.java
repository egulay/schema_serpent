package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.ImportPathResolver;
import io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.REJECTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportAuditServiceTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void writesPartialManifestRejectedRowAndArchivesSource() throws Exception {
        val source = temporaryDirectory.resolve("vendor prices.csv");
        Files.writeString(source, "header\nvalue");
        val service = service();
        val context = service.start(source);
        val rejection = new TransformationRowResult(
                2, REJECTED, null, List.of("invalid price"), List.of("review row"));

        service.rejected(context, rejection);
        service.complete(context, new ImportResult("a".repeat(64), 1, 0, 0, 1, 0));

        assertFalse(Files.exists(source));
        assertEquals(1, fileCount(temporaryDirectory.resolve("archive")));
        assertTrue(singleFileContent(temporaryDirectory.resolve("logs")).contains("\"status\":\"PARTIAL\""));
        val rejected = singleFileContent(temporaryDirectory.resolve("rejected"));
        assertTrue(rejected.contains("\"sourceRowNumber\":2"));
        assertTrue(rejected.contains("invalid price"));
        assertTrue(context.auditName().startsWith("vendor_prices.csv-"));
    }

    @Test
    void writesCompletedManifestForSuccessfulImport() throws Exception {
        val source = temporaryDirectory.resolve("vendor.tsv");
        Files.writeString(source, "header\nvalue");
        val service = service();
        val context = service.start(source);

        service.complete(context, new ImportResult("b".repeat(64), 10, 8, 2, 0, 0));

        val manifest = singleFileContent(temporaryDirectory.resolve("logs"));
        assertTrue(manifest.contains("\"status\":\"COMPLETED\""));
        assertTrue(manifest.contains("\"insertedRows\":8"));
        assertTrue(manifest.contains("\"duplicateRows\":2"));
    }

    @Test
    void writesFailureManifestAndMovesSourceToErrorDirectory() throws Exception {
        val source = temporaryDirectory.resolve("broken.xlsx");
        Files.writeString(source, "broken");
        val service = service();
        val context = service.start(source);

        service.failed(context, new IllegalStateException("scenario generation failed"));

        assertFalse(Files.exists(source));
        assertEquals(1, fileCount(temporaryDirectory.resolve("error")));
        val manifest = singleFileContent(temporaryDirectory.resolve("logs"));
        assertTrue(manifest.contains("\"status\":\"FAILED\""));
        assertTrue(manifest.contains("java.lang.IllegalStateException"));
        assertTrue(manifest.contains("scenario generation failed"));
    }

    @Test
    void initializeDirectoriesCreatesEveryLifecycleDirectory() {
        service().initializeDirectories();

        Stream.of("archive", "error", "logs", "rejected")
                .map(temporaryDirectory::resolve)
                .forEach(path -> assertTrue(Files.isDirectory(path)));
    }

    private ImportAuditService service() {
        val properties = new ImportDirectoryProperties(
                temporaryDirectory.resolve("import"),
                temporaryDirectory.resolve("archive"),
                temporaryDirectory.resolve("error"),
                temporaryDirectory.resolve("logs"),
                temporaryDirectory.resolve("rejected"),
                1, 10, 100, Duration.ofSeconds(1), 1);
        return new ImportAuditService(properties, new ImportPathResolver(), new ObjectMapper());
    }

    private long fileCount(Path directory) throws Exception {
        try (val files = Files.list(directory)) {
            return files.count();
        }
    }

    private String singleFileContent(Path directory) throws Exception {
        try (val files = Files.list(directory)) {
            return Files.readString(files.findFirst().orElseThrow());
        }
    }
}
