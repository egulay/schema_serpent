/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import java.util.List;
import java.util.Map;

public record ReportPage(
        List<Column> columns,
        List<Map<String, Object>> rows,
        PageMetadata page
) {
    public record Column(String name, ReportField.ValueType type) {
    }

    public record PageMetadata(int number, int size, long totalRows, long totalPages) {
    }
}
