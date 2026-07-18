/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.ImportPathResolver;
import io.gulay.schemaserpent.data.repository.VendorPriceImportRepository;
import io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import java.util.UUID;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.REJECTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ImportAuditServiceTest {

    @TempDir
    Path temporaryDirectory;

    private final VendorPriceImportRepository importRepository = mock(VendorPriceImportRepository.class);

    @BeforeEach
    void setUp() {
        when(importRepository.start(anyString(), any())).thenReturn(UUID.randomUUID());
    }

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
        verify(importRepository).complete(any(), any(), any(), any(Long.class), anyString());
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
        assertTrue(manifest.contains("\"importId\":\"" + context.importId() + "\""));
        assertTrue(manifest.contains("\"durationMs\":"));
        verify(importRepository).complete(any(), any(), any(), any(Long.class), anyString());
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
        verify(importRepository).fail(any(), any(), any(Long.class), anyString(), anyString(), anyString());
    }

    @Test
    void initializeDirectoriesCreatesEveryLifecycleDirectory() {
        service().initializeDirectories();

        Stream.of("archive", "error", "logs", "rejected")
                .map(temporaryDirectory::resolve)
                .forEach(path -> assertTrue(Files.isDirectory(path)));
    }

    @Test
    void storesSourceMetadataAndChunkProgressInDatabaseAudit() throws Exception {
        val source = temporaryDirectory.resolve("vendor.csv");
        Files.writeString(source, "header\nvalue");
        val service = service();
        val context = service.start(source);
        val scenario = java.util.Map.<String, Object>of("confidence", 0.95);
        val progress = new ImportResult("c".repeat(64), 10, 7, 1, 1, 1);

        service.sourceMetadata(context, "c".repeat(64), VendorPriceFilePreview.FileFormat.CSV,
                Files.size(source));
        service.transformationScenario(context, scenario);
        service.progress(context, progress);

        verify(importRepository).updateSourceMetadata(
                context.importId(), "c".repeat(64), "CSV", Files.size(source));
        verify(importRepository).updateTransformationScenario(context.importId(), scenario);
        verify(importRepository).updateProgress(context.importId(), progress);
    }

    @Test
    void recoversUnfinishedDatabaseImportsBeforeDirectoryRescan() {
        when(importRepository.failProcessingImports(any(), anyString(), anyString())).thenReturn(2);

        service().recoverInterruptedImports();

        verify(importRepository).failProcessingImports(any(),
                org.mockito.ArgumentMatchers.eq("APPLICATION_RESTART"), anyString());
    }

    private ImportAuditService service() {
        val properties = new ImportDirectoryProperties(
                temporaryDirectory.resolve("import"),
                temporaryDirectory.resolve("archive"),
                temporaryDirectory.resolve("error"),
                temporaryDirectory.resolve("logs"),
                temporaryDirectory.resolve("rejected"),
                1, 10, 100, 3, Duration.ofMillis(1), Duration.ofSeconds(1), 1);
        return new ImportAuditService(properties, new ImportPathResolver(), new ObjectMapper(), importRepository);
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
