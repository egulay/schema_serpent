/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import org.jspecify.annotations.Nullable;

import java.util.List;

public record ReportQueryRequest(
        @Nullable RowMode rowMode,
        @Nullable List<String> select,
        @Nullable List<Metric> metrics,
        @Nullable List<String> groupBy,
        @Nullable Filter where,
        @Nullable Filter having,
        @Nullable List<Sort> sort,
        @Nullable Page page
) {
    public enum RowMode {
        ALL,
        LATEST_PER_PRODUCT
    }

    public enum Aggregation {
        COUNT,
        COUNT_DISTINCT,
        SUM,
        AVG,
        MIN,
        MAX
    }

    public enum FilterOperator {
        EQ,
        NE,
        GT,
        GTE,
        LT,
        LTE,
        IN,
        NOT_IN,
        BETWEEN,
        LIKE,
        ILIKE,
        IS_NULL,
        IS_NOT_NULL,
        JSON_CONTAINS
    }

    public enum LogicalOperator {
        AND,
        OR
    }

    public enum SortDirection {
        ASC,
        DESC
    }

    public record Metric(Aggregation function, String field, String alias) {
    }

    public record Filter(
            @Nullable LogicalOperator logic,
            @Nullable List<Filter> conditions,
            @Nullable String field,
            @Nullable FilterOperator operator,
            @Nullable Object value,
            @Nullable List<Object> values
    ) {
    }

    public record Sort(String field, @Nullable SortDirection direction) {
    }

    public record Page(@Nullable Integer number, @Nullable Integer size) {
    }
}
