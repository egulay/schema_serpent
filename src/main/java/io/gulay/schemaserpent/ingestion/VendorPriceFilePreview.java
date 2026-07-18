/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import java.util.List;

public record VendorPriceFilePreview(
        String fileName,
        FileFormat format,
        String sheetName,
        long headerRow,
        List<String> headers,
        List<SourceRow> rows
) {
    public enum FileFormat {
        CSV,
        TSV,
        XLS,
        XLSX
    }

    public record SourceRow(long rowNumber, List<String> values) {
    }
}
