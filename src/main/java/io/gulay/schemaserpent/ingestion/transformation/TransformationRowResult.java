/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import java.util.List;

public record TransformationRowResult(
        long sourceRowNumber,
        Status status,
        VendorPriceDraft value,
        List<String> errors,
        List<String> warnings
) {
    public TransformationRowResult {
        errors = errors == null ? List.of() : List.copyOf(errors);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public enum Status {
        ACCEPTED,
        REJECTED,
        SKIPPED
    }
}
