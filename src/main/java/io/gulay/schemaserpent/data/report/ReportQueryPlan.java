/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static io.gulay.schemaserpent.data.report.ReportQueryRequest.*;

public record ReportQueryPlan(
        RowMode rowMode,
        List<ReportField> select,
        List<PlannedMetric> metrics,
        List<ReportField> groupBy,
        PlannedFilter where,
        PlannedFilter having,
        List<PlannedSort> sort,
        int pageNumber,
        int pageSize
) {
    public record PlannedMetric(Aggregation function, ReportField field, String alias) {
    }

    public record PlannedFilter(
            LogicalOperator logic,
            List<PlannedFilter> conditions,
            ReportField field,
            ReportField.ValueType valueType,
            String metricAlias,
            FilterOperator operator,
            Object value,
            List<Object> values
    ) {
    }

    public record PlannedSort(ReportField field, String metricAlias, SortDirection direction) {
    }

    public Map<String, PlannedMetric> metricsByAlias() {
        return metrics.stream().collect(Collectors.toUnmodifiableMap(
                PlannedMetric::alias, metric -> metric));
    }
}
