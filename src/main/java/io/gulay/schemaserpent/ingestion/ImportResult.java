/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

public record ImportResult(
        String sourceFileHash,
        long totalRows,
        long insertedRows,
        long duplicateRows,
        long rejectedRows,
        long skippedRows
) {
}
