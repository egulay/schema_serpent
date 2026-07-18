/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record TransformationScenario(
        String sheetName,
        Integer headerRow,
        List<FieldMapping> mappings,
        List<RowFilter> rowFilters,
        BigDecimal confidence,
        List<String> warnings
) {
    public TransformationScenario {
        mappings = mappings == null ? List.of() : List.copyOf(mappings);
        rowFilters = rowFilters == null ? List.of() : List.copyOf(rowFilters);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public record FieldMapping(
            TargetField target,
            SourceStrategy sourceStrategy,
            List<SourceColumn> sources,
            String literal,
            String separator,
            List<TransformationStep> steps
    ) {
        public FieldMapping {
            sources = sources == null ? List.of() : List.copyOf(sources);
            steps = steps == null ? List.of() : List.copyOf(steps);
        }
    }

    public record SourceColumn(int index, String name) {
    }

    public record TransformationStep(
            Operation operation,
            Map<String, String> parameters,
            Map<String, String> lookup,
            List<String> values
    ) {
        public TransformationStep {
            parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
            lookup = lookup == null ? Map.of() : Map.copyOf(lookup);
            values = values == null ? List.of() : List.copyOf(values);
        }
    }

    public record RowFilter(LogicalOperator logic, List<RowCondition> conditions) {
        public RowFilter {
            conditions = conditions == null ? List.of() : List.copyOf(conditions);
        }
    }

    public record RowCondition(
            SourceColumn source,
            ConditionOperator operator,
            String value,
            List<String> values
    ) {
        public RowCondition {
            values = values == null ? List.of() : List.copyOf(values);
        }
    }

    public enum TargetField {
        VENDOR_NAME,
        VENDOR_PRODUCT_CODE,
        PRODUCT_NAME,
        PRODUCT_DETAILS,
        CATEGORY,
        LIST_PRICE,
        SALE_PRICE,
        VAT_RATE,
        CURRENCY
    }

    public enum SourceStrategy {
        SINGLE,
        FIRST_NON_BLANK,
        CONCAT,
        LITERAL
    }

    public enum Operation {
        TRIM,
        NORMALIZE_WHITESPACE,
        UPPERCASE,
        LOWERCASE,
        TITLE_CASE,
        NULL_IF_EMPTY,
        NULL_IF_IN,
        LOOKUP,
        REGEX_EXTRACT,
        REGEX_REPLACE,
        PARSE_DECIMAL,
        PARSE_PERCENT,
        NORMALIZE_CURRENCY,
        MULTIPLY,
        ROUND
    }

    public enum LogicalOperator {
        AND,
        OR
    }

    public enum ConditionOperator {
        IS_EMPTY,
        IS_NOT_EMPTY,
        EQ,
        NE,
        CONTAINS,
        STARTS_WITH,
        ENDS_WITH,
        MATCHES,
        IN,
        NOT_IN
    }
}
