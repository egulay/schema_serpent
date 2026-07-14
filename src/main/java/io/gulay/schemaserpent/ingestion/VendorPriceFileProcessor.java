package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.repository.VendorPriceReportRepository;
import io.gulay.schemaserpent.ingestion.transformation.TransformationEngine;
import io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult;
import io.gulay.schemaserpent.ingestion.transformation.TransformationScenario;
import io.gulay.schemaserpent.ingestion.transformation.TransformationScenarioGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.csv.CSVFormat;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import tools.jackson.databind.ObjectMapper;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.SourceRow;

@Slf4j
@Service
@RequiredArgsConstructor
public class VendorPriceFileProcessor {
    private static final int PREVIEW_ROW_LIMIT = 20;
    private static final int MAX_COLUMN_COUNT = 500;

    private final TransformationScenarioGenerator scenarioGenerator;
    private final TransformationEngine transformationEngine;
    private final VendorPriceReportRepository repository;
    private final ImportDirectoryProperties properties;
    private final ObjectMapper objectMapper;
    private final ImportAuditService auditService;

    public ImportResult process(Path file, ImportAuditService.ImportContext importContext) {
        val preview = readPreview(file);
        log.info("Vendor price file opened: file={}, format={}, sheet={}, columns={}, previewRows={}",
                preview.fileName(), preview.format(), preview.sheetName(),
                preview.headers().size(), preview.rows().size());
        if (preview.rows().isEmpty()) {
            throw new IllegalArgumentException("Vendor price file contains no data rows: " + file);
        }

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

        val sourceHash = sha256(file);
        val scenarioMap = scenarioMap(scenario);
        val statistics = importRows(file, preview, scenario, sourceHash, scenarioMap, importContext);
        log.info("Vendor price import completed: file={}, inserted={}, duplicates={}, rejected={}, skipped={}",
                preview.fileName(), statistics.inserted, statistics.duplicates,
                statistics.rejected, statistics.skipped);
        return new ImportResult(sourceHash, statistics.totalRows, statistics.inserted,
                statistics.duplicates, statistics.rejected, statistics.skipped);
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
            Map<String, Object> scenarioMap,
            ImportAuditService.ImportContext importContext
    ) {
        try {
            return switch (preview.format()) {
                case CSV -> importDelimited(file, preview, scenario, sourceHash, scenarioMap, importContext, ',');
                case TSV -> importDelimited(file, preview, scenario, sourceHash, scenarioMap, importContext, '\t');
                case XLS, XLSX -> importWorkbook(file, preview, scenario, sourceHash, scenarioMap, importContext);
            };
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Cannot import vendor price file " + file, exception);
        }
    }

    private ImportStatistics importDelimited(
            Path file,
            VendorPriceFilePreview preview,
            TransformationScenario scenario,
            String sourceHash,
            Map<String, Object> scenarioMap,
            ImportAuditService.ImportContext importContext,
            char delimiter
    ) throws IOException {
        val csvFormat = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .get();
        val statistics = new ImportStatistics();
        val chunk = new ArrayList<SourceRow>(properties.chunkSize());
        try (val reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
             val parser = csvFormat.parse(reader)) {
            parser.stream().forEach(record -> {
                chunk.add(new SourceRow(
                        record.getRecordNumber() + 1,
                        IntStream.range(0, preview.headers().size())
                                .mapToObj(index -> index < record.size() ? record.get(index) : "")
                                .toList()));
                if (chunk.size() == properties.chunkSize()) {
                    persistChunk(chunk, preview.fileName(), sourceHash, scenarioMap, scenario,
                            statistics, importContext);
                    chunk.clear();
                }
            });
            persistChunk(chunk, preview.fileName(), sourceHash, scenarioMap, scenario, statistics, importContext);
        }
        return statistics;
    }

    private ImportStatistics importWorkbook(
            Path file,
            VendorPriceFilePreview preview,
            TransformationScenario scenario,
            String sourceHash,
            Map<String, Object> scenarioMap,
            ImportAuditService.ImportContext importContext
    ) throws IOException {
        val statistics = new ImportStatistics();
        val chunk = new ArrayList<SourceRow>(properties.chunkSize());
        try (val inputStream = Files.newInputStream(file);
             val workbook = WorkbookFactory.create(inputStream)) {
            val sheet = workbook.getSheet(preview.sheetName());
            if (sheet == null) {
                throw new IllegalArgumentException("Scenario worksheet no longer exists: " + preview.sheetName());
            }
            val formatter = new DataFormatter(Locale.ROOT);
            val evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            IntStream.range(Math.toIntExact(preview.headerRow()), sheet.getLastRowNum() + 1)
                    .mapToObj(sheet::getRow)
                    .filter(row -> !isEmpty(row, formatter, evaluator))
                    .forEach(row -> {
                        chunk.add(new SourceRow(
                                row.getRowNum() + 1L,
                                IntStream.range(0, preview.headers().size())
                                        .mapToObj(index -> cellValue(row, index, formatter, evaluator))
                                        .toList()));
                        if (chunk.size() == properties.chunkSize()) {
                            persistChunk(chunk, preview.fileName(), sourceHash, scenarioMap, scenario,
                                    statistics, importContext);
                            chunk.clear();
                        }
                    });
            persistChunk(chunk, preview.fileName(), sourceHash, scenarioMap, scenario, statistics, importContext);
        }
        return statistics;
    }

    private void persistChunk(
            List<SourceRow> rows,
            String fileName,
            String sourceHash,
            Map<String, Object> scenarioMap,
            TransformationScenario scenario,
            ImportStatistics statistics,
            ImportAuditService.ImportContext importContext
    ) {
        if (rows.isEmpty()) {
            return;
        }
        val results = rows.stream().map(row -> transformationEngine.transform(scenario, row)).toList();
        statistics.totalRows += results.size();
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

        val models = results.stream()
                .filter(result -> result.status() == TransformationRowResult.Status.ACCEPTED)
                .map(result -> model(result, fileName, sourceHash, scenarioMap))
                .toList();
        val inserted = repository.saveAll(models);
        statistics.inserted += inserted;
        statistics.duplicates += models.size() - inserted;
    }

    private VendorPriceModel model(
            TransformationRowResult result,
            String fileName,
            String sourceHash,
            Map<String, Object> scenarioMap
    ) {
        val draft = result.value();
        return VendorPriceModel.builder()
                .id(UUID.randomUUID())
                .vendorName(draft.vendorName())
                .vendorProductCode(draft.vendorProductCode())
                .productName(draft.productName())
                .productDetails(draft.productDetails())
                .category(draft.category())
                .listPrice(draft.listPrice())
                .salePrice(draft.salePrice())
                .vatRate(draft.vatRate())
                .currency(draft.currency())
                .sourceFileName(fileName)
                .sourceFileHash(sourceHash)
                .sourceRowNumber(Math.toIntExact(result.sourceRowNumber()))
                .transformationScenario(scenarioMap)
                .build();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> scenarioMap(TransformationScenario scenario) {
        return objectMapper.convertValue(scenario, Map.class);
    }

    private String sha256(Path file) {
        try {
            val digest = MessageDigest.getInstance("SHA-256");
            try (val input = new DigestInputStream(Files.newInputStream(file), digest)) {
                input.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot calculate source file hash for " + file, exception);
        }
    }

    private static final class ImportStatistics {
        private long totalRows;
        private long inserted;
        private long duplicates;
        private long rejected;
        private long skipped;
    }

    public VendorPriceFilePreview readPreview(Path file) {
        validateFile(file);
        val format = format(file);
        try {
            return switch (format) {
                case CSV -> readDelimited(file, format, ',');
                case TSV -> readDelimited(file, format, '\t');
                case XLS, XLSX -> readWorkbook(file, format);
            };
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Cannot open vendor price file " + file, exception);
        }
    }

    private VendorPriceFilePreview readDelimited(Path file, FileFormat format, char delimiter) throws IOException {
        val csvFormat = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .get();

        try (val reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
             val parser = csvFormat.parse(reader)) {
            val headers = cleanHeaders(parser.getHeaderNames());
            validateHeaders(file, headers);
            val rows = parser.stream()
                    .limit(PREVIEW_ROW_LIMIT)
                    .map(record -> new SourceRow(
                            record.getRecordNumber() + 1,
                            IntStream.range(0, headers.size())
                                    .mapToObj(index -> index < record.size() ? record.get(index) : "")
                                    .toList()))
                    .toList();
            return new VendorPriceFilePreview(
                    file.getFileName().toString(), format, null, 1L, headers, rows);
        }
    }

    private VendorPriceFilePreview readWorkbook(Path file, FileFormat format) throws IOException {
        try (val inputStream = Files.newInputStream(file);
             val workbook = WorkbookFactory.create(inputStream)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("Workbook contains no sheets: " + file);
            }

            val sheet = workbook.getSheetAt(0);
            val formatter = new DataFormatter(Locale.ROOT);
            val evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            val headerIndex = IntStream.rangeClosed(sheet.getFirstRowNum(), sheet.getLastRowNum())
                    .filter(index -> !isEmpty(sheet.getRow(index), formatter, evaluator))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Workbook sheet is empty: " + file));
            val headerRow = sheet.getRow(headerIndex);
            val columnCount = headerRow.getLastCellNum();
            if (columnCount < 1 || columnCount > MAX_COLUMN_COUNT) {
                throw new IllegalArgumentException("File must contain between 1 and "
                        + MAX_COLUMN_COUNT + " columns: " + file);
            }

            val headers = cleanHeaders(IntStream.range(0, columnCount)
                    .mapToObj(index -> cellValue(headerRow, index, formatter, evaluator))
                    .toList());
            validateHeaders(file, headers);
            val rows = IntStream.range(headerIndex + 1, sheet.getLastRowNum() + 1)
                    .mapToObj(sheet::getRow)
                    .filter(row -> !isEmpty(row, formatter, evaluator))
                    .limit(PREVIEW_ROW_LIMIT)
                    .map(row -> new SourceRow(
                            row.getRowNum() + 1L,
                            IntStream.range(0, headers.size())
                                    .mapToObj(index -> cellValue(row, index, formatter, evaluator))
                                    .toList()))
                    .toList();
            return new VendorPriceFilePreview(
                    file.getFileName().toString(), format, sheet.getSheetName(),
                    headerIndex + 1L, headers, rows);
        }
    }

    private boolean isEmpty(Row row, DataFormatter formatter,
                            org.apache.poi.ss.usermodel.FormulaEvaluator evaluator) {
        if (row == null || row.getLastCellNum() < 1) {
            return true;
        }
        return IntStream.range(0, row.getLastCellNum())
                .mapToObj(index -> cellValue(row, index, formatter, evaluator))
                .allMatch(String::isBlank);
    }

    private String cellValue(Row row, int index, DataFormatter formatter,
                             org.apache.poi.ss.usermodel.FormulaEvaluator evaluator) {
        val cell = row.getCell(index, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        return cell == null ? "" : formatter.formatCellValue(cell, evaluator).strip();
    }

    private List<String> cleanHeaders(List<String> headers) {
        return IntStream.range(0, headers.size())
                .mapToObj(index -> {
                    var header = headers.get(index) == null ? "" : headers.get(index).strip();
                    if (index == 0 && header.startsWith("\uFEFF")) {
                        header = header.substring(1).strip();
                    }
                    return header;
                })
                .toList();
    }

    private void validateHeaders(Path file, List<String> headers) {
        if (headers.isEmpty() || headers.size() > MAX_COLUMN_COUNT
                || headers.stream().allMatch(String::isBlank)) {
            throw new IllegalArgumentException("File must contain a non-empty header row with at most "
                    + MAX_COLUMN_COUNT + " columns: " + file);
        }
    }

    private void validateFile(Path file) {
        if (file == null || !Files.isRegularFile(file) || !Files.isReadable(file)) {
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
