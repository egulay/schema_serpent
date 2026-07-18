/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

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
import java.util.ArrayList;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.CSV;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.XLS;
import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.XLSX;
import static org.junit.jupiter.api.Assertions.assertEquals;

class StreamingTabularFileReaderTest {
    @TempDir
    Path temporaryDirectory;

    private final StreamingTabularFileReader reader = new StreamingTabularFileReader();

    @Test
    void streamsDelimitedRowsAfterResumeCheckpoint() throws Exception {
        val file = temporaryDirectory.resolve("prices.csv");
        Files.writeString(file, "Vendor,Code,Details\nSolgar,S-1,One\nOrzax,O-1\nBraun,B-1,Three\n");
        val preview = reader.preview(file, CSV, 2, 20);
        val rows = new ArrayList<VendorPriceFilePreview.SourceRow>();

        reader.readRows(file, preview, 2, rows::add);

        assertEquals(2, rows.size());
        assertEquals(3, rows.get(0).rowNumber());
        assertEquals(java.util.List.of("Orzax", "O-1", ""), rows.get(0).values());
        assertEquals(4, rows.get(1).rowNumber());
    }

    @ParameterizedTest
    @ValueSource(strings = {"xls", "xlsx"})
    void streamsExcelRowsWithoutMaterializingWorkbook(String extension) throws Exception {
        val file = temporaryDirectory.resolve("prices." + extension);
        writeWorkbook(file, extension);
        val format = "xls".equals(extension) ? XLS : XLSX;
        val preview = reader.preview(file, format, 2, 20);
        val rows = new ArrayList<VendorPriceFilePreview.SourceRow>();

        reader.readRows(file, preview, 3, rows::add);

        assertEquals("Prices", preview.sheetName());
        assertEquals(2, preview.headerRow());
        assertEquals(java.util.List.of("Vendor", "Price"), preview.headers());
        assertEquals("42", preview.rows().get(0).values().get(1));
        assertEquals(1, rows.size());
        assertEquals(4, rows.get(0).rowNumber());
        assertEquals(java.util.List.of("Orzax", "15.5"), rows.get(0).values());
    }

    private void writeWorkbook(Path file, String extension) throws Exception {
        try (Workbook workbook = "xls".equals(extension) ? new HSSFWorkbook() : new XSSFWorkbook()) {
            val sheet = workbook.createSheet("Prices");
            val header = sheet.createRow(1);
            header.createCell(0).setCellValue("Vendor");
            header.createCell(1).setCellValue("Price");
            val first = sheet.createRow(2);
            first.createCell(0).setCellValue("Solgar");
            first.createCell(1).setCellFormula("40+2");
            val second = sheet.createRow(3);
            second.createCell(0).setCellValue("Orzax");
            second.createCell(1).setCellValue(15.5);
            workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(first.getCell(1));
            try (val output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
        }
    }
}
