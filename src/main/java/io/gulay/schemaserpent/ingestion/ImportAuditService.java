package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.ImportPathResolver;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImportAuditService {
    private static final DateTimeFormatter FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final ImportDirectoryProperties properties;
    private final ImportPathResolver pathResolver;
    private final ObjectMapper objectMapper;

    public ImportContext start(Path sourceFile) {
        initializeDirectories();
        val startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        val fileName = sourceFile.getFileName().toString();
        val auditName = safeName(fileName) + "-" + FILE_TIMESTAMP.format(startedAt) + "-"
                + UUID.randomUUID().toString().substring(0, 8);
        val context = new ImportContext(sourceFile, fileName, auditName, startedAt);
        writeManifest(context, "PROCESSING", null, null);
        return context;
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
        writeManifest(context, status, result, null);
        moveSource(context.sourceFile(), pathResolver.resolve(properties.archivePath()), context.auditName());
    }

    public void failed(ImportContext context, Exception failure) {
        try {
            writeManifest(context, "FAILED", null, failure);
        } catch (RuntimeException auditFailure) {
            failure.addSuppressed(auditFailure);
            log.error("Could not write failed-import manifest for {}\n{}",
                    context.fileName(), asString(auditFailure));
        }
        try {
            moveSource(context.sourceFile(), pathResolver.resolve(properties.errorPath()), context.auditName());
        } catch (RuntimeException moveFailure) {
            failure.addSuppressed(moveFailure);
            log.error("Could not move failed import {} to error directory\n{}",
                    context.fileName(), asString(moveFailure));
        }
    }

    private void writeManifest(ImportContext context, String status, ImportResult result, Exception failure) {
        val completedAt = "PROCESSING".equals(status) ? null : OffsetDateTime.now(ZoneOffset.UTC);
        val manifest = new ImportManifest(
                context.fileName(), result == null ? null : result.sourceFileHash(), status,
                context.startedAt(), completedAt,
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
            List.of(properties.archivePath(), properties.errorPath(), properties.logPath(), properties.rejectedPath())
                    .stream()
                    .map(pathResolver::resolve)
                    .forEach(this::createDirectory);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Cannot initialize import lifecycle directories", exception);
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

    public record ImportContext(Path sourceFile, String fileName, String auditName, OffsetDateTime startedAt) {
    }

    private record ImportManifest(
            String fileName,
            String sourceFileHash,
            String status,
            OffsetDateTime startedAt,
            OffsetDateTime completedAt,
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
