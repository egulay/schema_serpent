/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.report.VendorPriceImportDetails;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.ingestion.ImportResult;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface VendorPriceImportRepository {
    UUID start(String sourceFileName, OffsetDateTime startedAt);

    void updateSourceMetadata(
            UUID importId,
            String sourceFileHash,
            String sourceFormat,
            long sourceFileSize
    );

    void updateTransformationScenario(UUID importId, Map<String, Object> transformationScenario);

    void updateProgress(UUID importId, ImportResult result);

    void complete(
            UUID importId,
            ImportResult result,
            OffsetDateTime finishedAt,
            long durationMs,
            String destinationFileName
    );

    void fail(
            UUID importId,
            OffsetDateTime finishedAt,
            long durationMs,
            String errorType,
            String errorMessage,
            String destinationFileName
    );

    int failProcessingImports(OffsetDateTime finishedAt, String errorType, String errorMessage);

    VendorPriceImportPage find(
            VendorPriceImportQueryRequest request,
            OffsetDateTime startedFrom,
            OffsetDateTime startedToExclusive
    );

    Optional<VendorPriceImportDetails> findById(UUID importId);
}
