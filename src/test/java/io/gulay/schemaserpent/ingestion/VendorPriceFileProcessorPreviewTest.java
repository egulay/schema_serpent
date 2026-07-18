/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import lombok.val;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.IntStream;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.CSV;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.TSV;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.XLS;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.XLSX;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VendorPriceFileProcessorPreviewTest {

    @TempDir
    Path temporaryDirectory;

    private final ImportDirectoryProperties properties = new ImportDirectoryProperties(
            Path.of("import"), Path.of("archive"), Path.of("error"), Path.of("logs"), Path.of("rejected"),
            1, 10, 100, 3, Duration.ofMillis(1), Duration.ofMillis(1), 1);
    private final VendorPriceFileProcessor processor = new VendorPriceFileProcessor(
            null, null, null, properties, null, null, null, null, null,
            new StreamingTabularFileReader(), new ImportRetryExecutor(properties));

    @Test
    void readsCsvHeadersQuotedValuesAndBom() throws Exception {
        val file = temporaryDirectory.resolve("prices.csv");
        Files.writeString(file, "\uFEFFVendor,Code,Product\nSolgar,001,\"Vitamin C, 1000mg\"\n");

        val preview = processor.readPreview(file);

        assertEquals(CSV, preview.format());
        assertNull(preview.sheetName());
        assertEquals(1, preview.headerRow());
        assertEquals(java.util.List.of("Vendor", "Code", "Product"), preview.headers());
        assertEquals(2, preview.rows().get(0).rowNumber());
        assertEquals("Vitamin C, 1000mg", preview.rows().get(0).values().get(2));
    }

    @Test
    void readsTsvAndPadsMissingTrailingColumns() throws Exception {
        val file = temporaryDirectory.resolve("prices.tsv");
        Files.writeString(file, "Vendor\tCode\tDetails\nSolgar\t001\n");

        val preview = processor.readPreview(file);

        assertEquals(TSV, preview.format());
        assertEquals(java.util.List.of("Solgar", "001", ""), preview.rows().get(0).values());
    }

    @ParameterizedTest
    @ValueSource(strings = {"xls", "xlsx"})
    void readsLegacyAndModernExcelWithBlankLeadingRowAndFormula(String extension) throws Exception {
        val file = temporaryDirectory.resolve("prices." + extension);
        try (val workbook = workbook(extension)) {
            val sheet = workbook.createSheet("Vendor Prices");
            val header = sheet.createRow(1);
            header.createCell(0).setCellValue("Vendor");
            header.createCell(1).setCellValue("Price");
            val data = sheet.createRow(2);
            data.createCell(0).setCellValue("Solgar");
            data.createCell(1).setCellFormula("40+2");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(data.getCell(1));
            try (val output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
        }

        val preview = processor.readPreview(file);

        assertEquals("Vendor Prices", preview.sheetName());
        assertEquals(2, preview.headerRow());
        assertEquals("42", preview.rows().get(0).values().get(1));
        assertEquals("xls".equals(extension) ? XLS : XLSX, preview.format());
    }

    @Test
    void limitsPreviewToTwentyRows() throws Exception {
        val file = temporaryDirectory.resolve("large.csv");
        val rows = IntStream.rangeClosed(1, 25)
                .mapToObj(index -> "Vendor," + index)
                .collect(java.util.stream.Collectors.joining("\n"));
        Files.writeString(file, "Vendor,Code\n" + rows + "\n");

        val preview = processor.readPreview(file);

        assertEquals(20, preview.rows().size());
        assertEquals(21, preview.rows().get(19).rowNumber());
    }

    @Test
    void supportsCaseInsensitiveExtension() throws Exception {
        val file = temporaryDirectory.resolve("prices.CSV");
        Files.writeString(file, "Vendor\nSolgar\n");

        assertEquals(CSV, processor.readPreview(file).format());
    }

    @Test
    void rejectsMissingUnreadableAndUnsupportedFiles() throws Exception {
        val unsupported = temporaryDirectory.resolve("prices.json");
        Files.writeString(unsupported, "{}");
        val noExtension = temporaryDirectory.resolve("prices");
        Files.writeString(noExtension, "data");

        assertThrows(IllegalArgumentException.class,
                () -> processor.readPreview(temporaryDirectory.resolve("missing.csv")));
        assertThrows(IllegalArgumentException.class, () -> processor.readPreview(unsupported));
        assertThrows(IllegalArgumentException.class, () -> processor.readPreview(noExtension));
        assertThrows(IllegalArgumentException.class, () -> processor.readPreview(null));
    }

    @Test
    void rejectsDelimitedFileWithoutMeaningfulHeaders() throws Exception {
        val file = temporaryDirectory.resolve("blank.csv");
        Files.writeString(file, ",,\n1,2,3\n");

        assertThrows(IllegalStateException.class, () -> processor.readPreview(file));
    }

    private Workbook workbook(String extension) {
        return "xls".equals(extension) ? new HSSFWorkbook() : new XSSFWorkbook();
    }
}
