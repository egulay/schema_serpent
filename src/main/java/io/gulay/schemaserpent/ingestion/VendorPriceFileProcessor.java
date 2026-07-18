/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.repository.VendorPriceReportRepository;
import io.gulay.schemaserpent.data.service.TcmbExchangeRateService;
import io.gulay.schemaserpent.ingestion.transformation.TransformationEngine;
import io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult;
import io.gulay.schemaserpent.ingestion.transformation.TransformationScenario;
import io.gulay.schemaserpent.ingestion.transformation.TransformationScenarioGenerator;
import io.gulay.schemaserpent.util.CurrencyConversionCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.LocalDate;
import java.util.Optional;

import tools.jackson.databind.ObjectMapper;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.SourceRow;
import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Service
@RequiredArgsConstructor
public class VendorPriceFileProcessor {
    private static final int PREVIEW_ROW_LIMIT = 20;
    private static final int MAX_COLUMN_COUNT = 500;
    private static final int MAX_CONSECUTIVE_FAILED_CHUNKS = 3;
    private static final String CONVERTED_CURRENCY = "TRY";

    private final TransformationScenarioGenerator scenarioGenerator;
    private final TransformationEngine transformationEngine;
    private final VendorPriceReportRepository repository;
    private final ImportDirectoryProperties properties;
    private final ObjectMapper objectMapper;
    private final ImportAuditService auditService;
    private final TcmbExchangeRateService exchangeRateService;
    private final TcmbExchangeRateProperties exchangeRateProperties;
    private final CurrencyConversionCalculator conversionCalculator;
    private final StreamingTabularFileReader fileReader;
    private final ImportRetryExecutor retryExecutor;

    public ImportResult process(Path file, ImportAuditService.ImportContext importContext) {
        val preview = readPreview(file);
        log.info("Vendor price file opened: file={}, format={}, sheet={}, columns={}, previewRows={}",
                preview.fileName(), preview.format(), preview.sheetName(),
                preview.headers().size(), preview.rows().size());
        if (preview.rows().isEmpty()) {
            throw new IllegalArgumentException("Vendor price file contains no data rows: " + file);
        }
        val sourceHash = sha256(file);
        auditService.sourceMetadata(importContext, sourceHash, preview.format(), sourceFileSize(file));

        var scenario = scenarioGenerator.generate(preview);
        var previewResults = transformationEngine.transformPreview(
                scenario, preview.headers(), preview.rows());
        if (previewFailed(previewResults)) {
            val firstFailure = rejectionDetails(previewResults);
            scenario = scenarioGenerator.repair(preview, scenario, firstFailure.toString());
            previewResults = transformationEngine.transformPreview(
                    scenario, preview.headers(), preview.rows());
        }
        val accepted = previewResults.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.ACCEPTED)
                .count();
        val rejected = previewResults.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.REJECTED)
                .count();
        val skipped = previewResults.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.SKIPPED)
                .count();
        log.info("Transformation preview completed: file={}, accepted={}, rejected={}, skipped={}",
                preview.fileName(), accepted, rejected, skipped);

        if (rejected > 0 || accepted == 0) {
            val rejectionDetails = rejectionDetails(previewResults);
            throw new IllegalStateException("Transformation scenario failed preview validation for "
                    + preview.fileName() + ": " + rejectionDetails);
        }

        val scenarioMap = scenarioMap(scenario);
        auditService.transformationScenario(importContext, scenarioMap);
        val importDate = LocalDate.now(exchangeRateProperties.zoneId());
        val effectiveRateDate = exchangeRateService.ensureRatesAvailable(importDate);
        log.info("Exchange rates prepared for vendor price import: file={}, importDate={}, effectiveRateDate={}",
                preview.fileName(), importDate, effectiveRateDate);
        val rateCache = new HashMap<String, TcmbExchangeRateService.ExchangeRateQuote>();
        val statistics = importRows(file, preview, scenario, sourceHash, importContext,
                importDate, rateCache);
        log.info("Vendor price import completed: file={}, inserted={}, duplicates={}, rejected={}, skipped={}",
                preview.fileName(), statistics.inserted, statistics.duplicates,
                statistics.rejected, statistics.skipped);
        return result(sourceHash, statistics);
    }

    private boolean previewFailed(List<TransformationRowResult> results) {
        return results.stream().anyMatch(result -> result.status() == TransformationRowResult.Status.REJECTED)
                || results.stream().noneMatch(result -> result.status() == TransformationRowResult.Status.ACCEPTED);
    }

    private List<String> rejectionDetails(List<TransformationRowResult> results) {
        return results.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.REJECTED)
                .limit(5)
                .map(result -> "row " + result.sourceRowNumber() + ": " + result.errors())
                .toList();
    }

    private ImportStatistics importRows(
            Path file,
            VendorPriceFilePreview preview,
            TransformationScenario scenario,
            String sourceHash,
            ImportAuditService.ImportContext importContext,
            LocalDate importDate,
            Map<String, TcmbExchangeRateService.ExchangeRateQuote> rateCache
    ) {
        val statistics = new ImportStatistics();
        try {
            retryExecutor.executeIo("stream " + preview.fileName(), () -> {
                log.info("Streaming vendor price source: file={}, resumeAfterRow={}",
                        preview.fileName(), statistics.lastProcessedRow);
                val chunk = new ArrayList<SourceRow>(properties.chunkSize());
                fileReader.readRows(file, preview, statistics.lastProcessedRow, row -> {
                    chunk.add(row);
                    if (chunk.size() == properties.chunkSize()) {
                        persistChunk(chunk, preview.fileName(), sourceHash, scenario,
                                statistics, importContext, importDate, rateCache);
                        chunk.clear();
                    }
                });
                persistChunk(chunk, preview.fileName(), sourceHash, scenario, statistics,
                        importContext, importDate, rateCache);
                return null;
            });
            return statistics;
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Cannot import vendor price file " + file, exception);
        }
    }

    private void persistChunk(
            List<SourceRow> rows,
            String fileName,
            String sourceHash,
            TransformationScenario scenario,
            ImportStatistics statistics,
            ImportAuditService.ImportContext importContext,
            LocalDate importDate,
            Map<String, TcmbExchangeRateService.ExchangeRateQuote> rateCache
    ) {
        if (rows.isEmpty()) {
            return;
        }
        val firstRow = Math.toIntExact(rows.get(0).rowNumber());
        val lastRow = Math.toIntExact(rows.get(rows.size() - 1).rowNumber());
        statistics.totalRows += rows.size();
        try {
            val existing = importedRows(sourceHash, firstRow, lastRow);
            statistics.duplicates += existing.size();
            val pendingRows = rows.stream()
                    .filter(row -> !existing.contains(Math.toIntExact(row.rowNumber())))
                    .toList();
            val results = pendingRows.stream()
                    .map(row -> transformationEngine.transform(scenario, row))
                    .toList();
            recordTransformationOutcomes(results, fileName, statistics, importContext);
            val models = results.stream()
                    .filter(result -> result.status() == TransformationRowResult.Status.ACCEPTED)
                    .map(result -> convertedModel(result, fileName, importDate,
                            rateCache, statistics, importContext))
                    .flatMap(Optional::stream)
                    .toList();
            try {
                val inserted = retryExecutor.executeDatabase(
                        "save " + fileName + " rows " + firstRow + "-" + lastRow,
                        () -> repository.saveAll(models));
                statistics.inserted += inserted;
                statistics.duplicates += models.size() - inserted;
                statistics.consecutiveFailedChunks = 0;
            } catch (ImportRetryExecutor.ChunkRetryExhaustedException exception) {
                rejectDatabaseChunk(models, fileName, importContext, statistics, exception);
                abortAfterRepeatedChunkFailures(fileName, statistics);
            }
        } catch (ImportRetryExecutor.ChunkRetryExhaustedException exception) {
            rejectSourceChunk(rows, fileName, importContext, statistics, exception);
            abortAfterRepeatedChunkFailures(fileName, statistics);
        } finally {
            statistics.lastProcessedRow = Math.max(statistics.lastProcessedRow, rows.get(rows.size() - 1).rowNumber());
            auditService.progress(importContext, result(sourceHash, statistics));
        }
    }

    private Set<Integer> importedRows(String sourceHash, int firstRow, int lastRow) {
        return retryExecutor.executeDatabase(
                "resume lookup rows " + firstRow + "-" + lastRow,
                () -> repository.findImportedSourceRows(sourceHash, firstRow, lastRow));
    }

    private void recordTransformationOutcomes(
            List<TransformationRowResult> results,
            String fileName,
            ImportStatistics statistics,
            ImportAuditService.ImportContext importContext
    ) {
        statistics.rejected += results.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.REJECTED)
                .count();
        statistics.skipped += results.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.SKIPPED)
                .count();
        results.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.REJECTED)
                .limit(5)
                .forEach(result -> log.warn("Vendor price row rejected: file={}, row={}, errors={}",
                        fileName, result.sourceRowNumber(), result.errors()));
        results.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.REJECTED)
                .forEach(result -> auditService.rejected(importContext, result));
    }

    private void rejectDatabaseChunk(
            List<VendorPriceModel> models,
            String fileName,
            ImportAuditService.ImportContext importContext,
            ImportStatistics statistics,
            RuntimeException failure
    ) {
        statistics.consecutiveFailedChunks++;
        models.stream()
                .map(model -> rejectedChunkRow(model.getSourceRowNumber(), List.of(), failure))
                .forEach(result -> {
                    statistics.rejected++;
                    auditService.rejected(importContext, result);
                });
        log.error("Vendor price database chunk rejected: file={}; action=continuing with next chunk\n{}",
                fileName, asString(failure));
    }

    private void rejectSourceChunk(
            List<SourceRow> rows,
            String fileName,
            ImportAuditService.ImportContext importContext,
            ImportStatistics statistics,
            RuntimeException failure
    ) {
        statistics.consecutiveFailedChunks++;
        rows.stream()
                .map(row -> rejectedChunkRow(row.rowNumber(), List.of(), failure))
                .forEach(result -> {
                    statistics.rejected++;
                    auditService.rejected(importContext, result);
                });
        log.error("Vendor price resume lookup chunk rejected: file={}; action=continuing with next chunk\n{}",
                fileName, asString(failure));
    }

    private void abortAfterRepeatedChunkFailures(String fileName, ImportStatistics statistics) {
        if (statistics.consecutiveFailedChunks >= MAX_CONSECUTIVE_FAILED_CHUNKS) {
            throw new IllegalStateException("Aborting " + fileName + " after "
                    + statistics.consecutiveFailedChunks + " consecutive exhausted chunk failures; "
                    + "successfully committed chunks remain resumable");
        }
    }

    private TransformationRowResult rejectedChunkRow(
            long rowNumber,
            List<String> warnings,
            RuntimeException failure
    ) {
        return new TransformationRowResult(
                rowNumber,
                TransformationRowResult.Status.REJECTED,
                null,
                List.of("Transient chunk operation failed after retries: " + failure.getMessage()),
                warnings);
    }

    private Optional<VendorPriceModel> convertedModel(
            TransformationRowResult result,
            String fileName,
            LocalDate importDate,
            Map<String, TcmbExchangeRateService.ExchangeRateQuote> rateCache,
            ImportStatistics statistics,
            ImportAuditService.ImportContext importContext
    ) {
        val draft = result.value();
        try {
            val quote = rateCache.computeIfAbsent(draft.currency(),
                    currency -> exchangeRateService.getRate(currency, importDate));
            return Optional.of(VendorPriceModel.builder()
                    .id(UUID.randomUUID())
                    .importId(importContext.importId())
                    .vendorName(draft.vendorName())
                    .vendorProductCode(draft.vendorProductCode())
                    .productName(draft.productName())
                    .productDetails(draft.productDetails())
                    .category(draft.category())
                    .listPrice(draft.listPrice())
                    .salePrice(draft.salePrice())
                    .vatRate(draft.vatRate())
                    .currency(draft.currency())
                    .convertedCurrency(CONVERTED_CURRENCY)
                    .listPriceTry(conversionCalculator.toTry(draft.listPrice(), quote.normalizedTryRate()))
                    .salePriceTry(conversionCalculator.toTry(draft.salePrice(), quote.normalizedTryRate()))
                    .exchangeRateDate(quote.effectiveRateDate())
                    .exchangeRateValue(quote.normalizedTryRate())
                    .sourceRowNumber(Math.toIntExact(result.sourceRowNumber()))
                    .build());
        } catch (RuntimeException exception) {
            statistics.rejected++;
            val rejected = new TransformationRowResult(
                    result.sourceRowNumber(),
                    TransformationRowResult.Status.REJECTED,
                    null,
                    List.of("Currency conversion failed: " + exception.getMessage()),
                    result.warnings());
            log.warn("Vendor price row rejected during currency conversion: file={}, row={}\n{}",
                    fileName, result.sourceRowNumber(), asString(exception));
            auditService.rejected(importContext, rejected);
            return Optional.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> scenarioMap(TransformationScenario scenario) {
        return objectMapper.convertValue(scenario, Map.class);
    }

    private String sha256(Path file) {
        try {
            return retryExecutor.executeIo("calculate SHA-256 for " + file.getFileName(), () -> {
                try {
                    val digest = MessageDigest.getInstance("SHA-256");
                    try (val input = new DigestInputStream(Files.newInputStream(file), digest)) {
                        input.transferTo(java.io.OutputStream.nullOutputStream());
                    }
                    return HexFormat.of().formatHex(digest.digest());
                } catch (NoSuchAlgorithmException exception) {
                    throw new IllegalStateException("SHA-256 is unavailable", exception);
                }
            });
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot calculate source file hash for " + file, exception);
        }
    }

    private long sourceFileSize(Path file) {
        try {
            return retryExecutor.executeIo("read source size for " + file.getFileName(), () -> Files.size(file));
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read source file size for " + file, exception);
        }
    }

    private ImportResult result(String sourceHash, ImportStatistics statistics) {
        return new ImportResult(sourceHash, statistics.totalRows, statistics.inserted,
                statistics.duplicates, statistics.rejected, statistics.skipped);
    }

    private static final class ImportStatistics {
        private long totalRows;
        private long inserted;
        private long duplicates;
        private long rejected;
        private long skipped;
        private long lastProcessedRow;
        private int consecutiveFailedChunks;
    }

    public VendorPriceFilePreview readPreview(Path file) {
        validateFile(file);
        val format = format(file);
        try {
            return retryExecutor.executeIo("read preview for " + file.getFileName(),
                    () -> {
                        if (!Files.isReadable(file)) {
                            throw new IOException("Vendor price file is temporarily unreadable: " + file);
                        }
                        return fileReader.preview(file, format, PREVIEW_ROW_LIMIT, MAX_COLUMN_COUNT);
                    });
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Cannot open vendor price file " + file, exception);
        }
    }

    private void validateFile(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Vendor price file is not readable: " + file);
        }
    }

    private FileFormat format(Path file) {
        val fileName = file.getFileName().toString();
        val separator = fileName.lastIndexOf('.');
        if (separator < 0 || separator == fileName.length() - 1) {
            throw new IllegalArgumentException("Vendor price file has no supported extension: " + file);
        }
        return switch (fileName.substring(separator + 1).toLowerCase(Locale.ROOT)) {
            case "csv" -> FileFormat.CSV;
            case "tsv" -> FileFormat.TSV;
            case "xls" -> FileFormat.XLS;
            case "xlsx" -> FileFormat.XLSX;
            default -> throw new IllegalArgumentException("Unsupported vendor price file: " + file);
        };
    }
}
