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
