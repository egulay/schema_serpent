/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.ImportPathResolver;
import io.gulay.schemaserpent.data.repository.VendorPriceImportRepository;
import io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportAuditService {
    private static final DateTimeFormatter FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final ImportDirectoryProperties properties;
    private final ImportPathResolver pathResolver;
    private final ObjectMapper objectMapper;
    private final VendorPriceImportRepository importRepository;

    public ImportContext start(Path sourceFile) {
        initializeDirectories();
        val startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        val fileName = sourceFile.getFileName().toString();
        val importId = importRepository.start(fileName, startedAt);
        val auditName = safeName(fileName) + "-" + FILE_TIMESTAMP.format(startedAt) + "-"
                + UUID.randomUUID().toString().substring(0, 8);
        val context = new ImportContext(importId, sourceFile, fileName, auditName, startedAt);
        try {
            writeManifest(context, "PROCESSING", null, null);
            log.info("Vendor price import audit started: importId={}, file={}", importId, fileName);
            return context;
        } catch (RuntimeException exception) {
            val finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
            importRepository.fail(importId, finishedAt, durationMs(startedAt, finishedAt),
                    exception.getClass().getName(), safeMessage(exception), null);
            throw exception;
        }
    }

    public void sourceMetadata(
            ImportContext context,
            String sourceFileHash,
            VendorPriceFilePreview.FileFormat sourceFormat,
            long sourceFileSize
    ) {
        importRepository.updateSourceMetadata(context.importId(), sourceFileHash, sourceFormat.name(),
                sourceFileSize);
        log.info("Vendor price import metadata stored: importId={}, file={}, format={}, size={}",
                context.importId(), context.fileName(), sourceFormat, sourceFileSize);
    }

    public void transformationScenario(ImportContext context, Map<String, Object> transformationScenario) {
        importRepository.updateTransformationScenario(context.importId(), transformationScenario);
        log.info("Vendor price import scenario stored: importId={}, file={}",
                context.importId(), context.fileName());
    }

    public void progress(ImportContext context, ImportResult result) {
        try {
            importRepository.updateProgress(context.importId(), result);
        } catch (RuntimeException exception) {
            log.error("Could not update database import progress for {}; action=continuing import and relying "
                    + "on final status update\n{}", context.fileName(), asString(exception));
        }
    }

    public void rejected(ImportContext context, TransformationRowResult result) {
        val record = Map.of(
                "sourceRowNumber", result.sourceRowNumber(),
                "errors", result.errors(),
                "warnings", result.warnings());
        try {
            Files.writeString(rejectedFile(context), objectMapper.writeValueAsString(record) + System.lineSeparator(),
                    StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception exception) {
            log.error("Could not write rejected-row audit for {}\n{}", context.fileName(), asString(exception));
        }
    }

    public void complete(ImportContext context, ImportResult result) {
        val status = result.rejectedRows() > 0 ? "PARTIAL" : "COMPLETED";
        val finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        val destinationFileName = destinationFileName(context);
        writeManifest(context, status, result, null);
        importRepository.complete(context.importId(), result, finishedAt,
                durationMs(context.startedAt(), finishedAt), destinationFileName);
        moveSource(context.sourceFile(), pathResolver.resolve(properties.archivePath()), context.auditName());
        log.info("Vendor price import audit completed: importId={}, file={}, status={}, durationMs={}",
                context.importId(), context.fileName(), status, durationMs(context.startedAt(), finishedAt));
    }

    public void failed(ImportContext context, Exception failure) {
        try {
            writeManifest(context, "FAILED", null, failure);
        } catch (RuntimeException auditFailure) {
            failure.addSuppressed(auditFailure);
            log.error("Could not write failed-import manifest for {}\n{}",
                    context.fileName(), asString(auditFailure));
        }
        String destinationFileName = null;
        try {
            val errorDirectory = pathResolver.resolve(properties.errorPath());
            moveSource(context.sourceFile(), errorDirectory, context.auditName());
            destinationFileName = destinationFileName(context);
            log.warn("Failed import quarantined: file={}, action=moved source file to {}",
                    context.fileName(), errorDirectory);
        } catch (RuntimeException moveFailure) {
            failure.addSuppressed(moveFailure);
            log.error("Could not quarantine failed import {}; action=source file remains available for "
                            + "operator recovery\n{}",
                    context.fileName(), asString(moveFailure));
        }
        val finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        try {
            importRepository.fail(context.importId(), finishedAt,
                    durationMs(context.startedAt(), finishedAt), failure.getClass().getName(),
                    safeMessage(failure), destinationFileName);
            log.info("Vendor price import audit finalized as failed: importId={}, file={}, durationMs={}",
                    context.importId(), context.fileName(), durationMs(context.startedAt(), finishedAt));
        } catch (RuntimeException databaseFailure) {
            failure.addSuppressed(databaseFailure);
            log.error("Could not finalize failed database import audit for {}\n{}",
                    context.fileName(), asString(databaseFailure));
        }
    }

    public void interrupted(ImportContext context, InterruptedException failure) {
        try {
            writeManifest(context, "FAILED", null, failure);
        } catch (RuntimeException auditFailure) {
            failure.addSuppressed(auditFailure);
            log.error("Could not write interrupted-import manifest for {}\n{}",
                    context.fileName(), asString(auditFailure));
        }
        val finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        try {
            importRepository.fail(context.importId(), finishedAt,
                    durationMs(context.startedAt(), finishedAt), failure.getClass().getName(),
                    safeMessage(failure), null);
        } catch (RuntimeException databaseFailure) {
            failure.addSuppressed(databaseFailure);
            log.error("Could not finalize interrupted database import audit for {}\n{}",
                    context.fileName(), asString(databaseFailure));
        }
    }

    private void writeManifest(ImportContext context, String status, ImportResult result, Exception failure) {
        val completedAt = "PROCESSING".equals(status) ? null : OffsetDateTime.now(ZoneOffset.UTC);
        val manifest = new ImportManifest(
                context.importId(), context.fileName(), result == null ? null : result.sourceFileHash(), status,
                context.startedAt(), completedAt,
                completedAt == null ? null : durationMs(context.startedAt(), completedAt),
                result == null ? 0 : result.totalRows(),
                result == null ? 0 : result.insertedRows(),
                result == null ? 0 : result.duplicateRows(),
                result == null ? 0 : result.rejectedRows(),
                result == null ? 0 : result.skippedRows(),
                failure == null ? null : failure.getClass().getName(),
                failure == null ? null : safeMessage(failure));
        val logPath = pathResolver.resolve(properties.logPath());
        val target = logPath.resolve(context.auditName() + ".json");
        val temporary = logPath.resolve(context.auditName() + ".json.tmp");
        try {
            Files.writeString(temporary, objectMapper.writeValueAsString(manifest), StandardCharsets.UTF_8);
            atomicMove(temporary, target);
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot write import manifest " + target, exception);
        }
    }

    private void moveSource(Path source, Path destinationDirectory, String auditName) {
        if (!Files.exists(source)) {
            return;
        }
        val destination = destinationDirectory.resolve(auditName + "-" + source.getFileName());
        try {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot move import file to " + destination, exception);
        }
    }

    private String destinationFileName(ImportContext context) {
        return context.auditName() + "-" + context.sourceFile().getFileName();
    }

    private void atomicMove(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private Path rejectedFile(ImportContext context) {
        return pathResolver.resolve(properties.rejectedPath()).resolve(context.auditName() + ".jsonl");
    }

    public void initializeDirectories() {
        try {
            Stream.of(properties.archivePath(), properties.errorPath(), properties.logPath(),
                            properties.rejectedPath())
                    .map(pathResolver::resolve)
                    .forEach(this::createDirectory);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Cannot initialize import lifecycle directories", exception);
        }
    }

    public void recoverInterruptedImports() {
        val recovered = importRepository.failProcessingImports(
                OffsetDateTime.now(ZoneOffset.UTC),
                "APPLICATION_RESTART",
                "Application stopped before the import reached a final state; source files will be rescanned");
        if (recovered > 0) {
            log.warn("Recovered unfinished vendor price imports: count={}; action=marked FAILED before source "
                    + "directory rescan", recovered);
        }
    }

    private void createDirectory(Path directory) {
        try {
            Files.createDirectories(directory.toAbsolutePath().normalize());
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot create import lifecycle directory " + directory, exception);
        }
    }

    private String safeName(String fileName) {
        return fileName.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private String safeMessage(Exception exception) {
        val message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message.substring(0, Math.min(message.length(), 2_000));
    }

    private long durationMs(OffsetDateTime startedAt, OffsetDateTime finishedAt) {
        return Math.max(0, java.time.Duration.between(startedAt, finishedAt).toMillis());
    }

    public record ImportContext(
            UUID importId,
            Path sourceFile,
            String fileName,
            String auditName,
            OffsetDateTime startedAt
    ) {
    }

    private record ImportManifest(
            UUID importId,
            String fileName,
            String sourceFileHash,
            String status,
            OffsetDateTime startedAt,
            OffsetDateTime completedAt,
            Long durationMs,
            long totalRows,
            long insertedRows,
            long duplicateRows,
            long rejectedRows,
            long skippedRows,
            String errorType,
            String errorMessage
    ) {
    }
}
