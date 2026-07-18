/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import io.gulay.schemaserpent.data.model.VendorPriceImportStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record VendorPriceImportPage(
        List<ImportSummary> imports,
        PageMetadata page
) {
    public VendorPriceImportPage {
        imports = List.copyOf(imports);
    }

    public record ImportSummary(
            UUID id,
            String sourceFileName,
            String sourceFileHash,
            String sourceFormat,
            Long sourceFileSize,
            VendorPriceImportStatus status,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt,
            Long durationMs,
            long totalRows,
            long insertedRows,
            long duplicateRows,
            long rejectedRows,
            long skippedRows,
            String errorType,
            String errorMessage,
            String destinationFileName
    ) {
    }

    public record PageMetadata(
            int number,
            int size,
            long totalRows,
            long totalPages
    ) {
    }
}
