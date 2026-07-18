/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.report.ReportField;
import io.gulay.schemaserpent.data.report.ReportQueryPlan;
import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import lombok.val;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static io.gulay.schemaserpent.data.report.ReportQueryPlan.*;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.*;

@Component
public class ReportQueryPlanner {
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 500;
    private static final int MAX_FILTER_DEPTH = 8;
    private static final int MAX_FILTER_NODES = 100;
    private static final Pattern SAFE_ALIAS = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");

    public ReportQueryPlan plan(ReportQueryRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Report request is required");
        }

        val select = fields(request.select());
        val groupBy = fields(request.groupBy());
        val metrics = metrics(request.metrics());
        val metricsByAlias = metrics.stream()
                .collect(Collectors.toUnmodifiableMap(PlannedMetric::alias, Function.identity()));

        if (select.isEmpty() && metrics.isEmpty()) {
            throw new IllegalArgumentException("At least one selected field or metric is required");
        }
        val selectedNames = select.stream().map(ReportField::apiName).collect(Collectors.toSet());
        metrics.stream().map(PlannedMetric::alias).filter(selectedNames::contains).findFirst()
                .ifPresent(alias -> {
                    throw new IllegalArgumentException("Metric alias conflicts with a selected field: " + alias);
                });
        if (!metrics.isEmpty() && !new HashSet<>(groupBy).containsAll(select)) {
            throw new IllegalArgumentException("Every selected field must be included in groupBy when metrics are used");
        }

        val havingDomain = filterDomain(request.having(), metricsByAlias);
        val movedHaving = havingDomain == FilterDomain.ORDINARY ? request.having() : null;
        val whereRequest = combineWithAnd(request.where(), movedHaving);
        val havingRequest = havingDomain == FilterDomain.ORDINARY ? null : request.having();

        val whereCounter = new Counter();
        val where = filter(whereRequest, metricsByAlias, false, 0, whereCounter);
        val havingCounter = new Counter();
        val having = filter(havingRequest, metricsByAlias, true, 0, havingCounter);

        val sort = sorts(request.sort(), select, metricsByAlias);
        val pageNumber = request.page() == null || request.page().number() == null ? 0 : request.page().number();
        val pageSize = request.page() == null || request.page().size() == null
                ? DEFAULT_PAGE_SIZE : request.page().size();
        if (pageNumber < 0) {
            throw new IllegalArgumentException("Page number cannot be negative");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        return new ReportQueryPlan(
                request.rowMode() == null ? RowMode.ALL : request.rowMode(),
                select, metrics, groupBy, where, having, sort, pageNumber, pageSize);
    }

    private List<ReportField> fields(List<String> names) {
        if (names == null) {
            return List.of();
        }
        val fields = names.stream().map(ReportField::fromApiName).toList();
        if (new HashSet<>(fields).size() != fields.size()) {
            throw new IllegalArgumentException("Duplicate report fields are not allowed");
        }
        return fields;
    }

    private List<PlannedMetric> metrics(List<Metric> metrics) {
        if (metrics == null) {
            return List.of();
        }
        val aliases = new HashSet<String>();
        return metrics.stream().map(metric -> {
            if (metric == null || metric.function() == null || metric.field() == null
                    || metric.alias() == null || !SAFE_ALIAS.matcher(metric.alias()).matches()) {
                throw new IllegalArgumentException("Each metric requires a function, field, and safe alias");
            }
            val field = ReportField.fromApiName(metric.field());
            if (!field.supports(metric.function())) {
                throw new IllegalArgumentException(metric.function() + " is not supported for " + field.apiName());
            }
            if (!aliases.add(metric.alias())) {
                throw new IllegalArgumentException("Duplicate metric alias: " + metric.alias());
            }
            return new PlannedMetric(metric.function(), field, metric.alias());
        }).toList();
    }

    private PlannedFilter filter(Filter filter, Map<String, PlannedMetric> metrics, boolean having,
                                 int depth, Counter counter) {
        if (filter == null) {
            return null;
        }
        if (depth > MAX_FILTER_DEPTH || ++counter.value > MAX_FILTER_NODES) {
            throw new IllegalArgumentException("Filter expression is too complex");
        }
        val group = filter.conditions() != null && !filter.conditions().isEmpty();
        if (group) {
            if (filter.logic() == null || hasText(filter.field()) || filter.operator() != null || filter.value() != null
                    || filter.values() != null && !filter.values().isEmpty()) {
                throw new IllegalArgumentException("A filter group requires conditions and cannot contain a field operator");
            }
            return new PlannedFilter(filter.logic(), filter.conditions().stream()
                    .map(child -> filter(child, metrics, having, depth + 1, counter)).toList(),
                    null, null, null, null, null, List.of());
        }
        if (!hasText(filter.field()) || filter.operator() == null) {
            throw new IllegalArgumentException("A filter condition requires field and operator");
        }
        val operator = Objects.requireNonNull(filter.operator());

        val metric = having ? metrics.get(filter.field()) : null;
        if (having && metric == null) {
            throw new IllegalArgumentException("HAVING field must be a metric alias: " + filter.field());
        }
        val field = having ? metric.field() : ReportField.fromApiName(filter.field());
        val valueType = having ? metricValueType(metric) : field.valueType();
        val metricAlias = having ? metric.alias() : null;
        if (!ReportField.supports(valueType, operator)) {
            throw new IllegalArgumentException(operator + " is not supported for " + filter.field());
        }
        validateOperands(filter, operator);
        return new PlannedFilter(null, List.of(), field, valueType, metricAlias, operator,
                filter.value(), filter.values() == null ? List.of() : List.copyOf(filter.values()));
    }

    private void validateOperands(Filter filter, FilterOperator operator) {
        switch (operator) {
            case IS_NULL, IS_NOT_NULL -> {
                if (hasMeaningfulValue(filter.value())
                        || filter.values() != null && !filter.values().isEmpty()) {
                    throw new IllegalArgumentException(operator + " does not accept values");
                }
            }
            case IN, NOT_IN -> {
                if (filter.values() == null || filter.values().isEmpty() || filter.values().size() > 500) {
                    throw new IllegalArgumentException(operator + " requires 1 to 500 values");
                }
            }
            case BETWEEN -> {
                if (filter.values() == null || filter.values().size() != 2) {
                    throw new IllegalArgumentException("BETWEEN requires exactly two values");
                }
            }
            default -> {
                if (filter.value() == null) {
                    throw new IllegalArgumentException(operator + " requires a value");
                }
            }
        }
    }

    private List<PlannedSort> sorts(List<Sort> sorts, List<ReportField> select,
                                    Map<String, PlannedMetric> metrics) {
        if (sorts == null) {
            return List.of();
        }
        return sorts.stream().map(sort -> {
            if (sort == null || sort.field() == null) {
                throw new IllegalArgumentException("Sort field is required");
            }
            if (metrics.containsKey(sort.field())) {
                return new PlannedSort(metrics.get(sort.field()).field(), sort.field(),
                        sort.direction() == null ? SortDirection.ASC : sort.direction());
            }
            val field = ReportField.fromApiName(sort.field());
            if (!select.contains(field)) {
                throw new IllegalArgumentException("Sort field must be selected or be a metric alias: " + sort.field());
            }
            return new PlannedSort(field, null, sort.direction() == null ? SortDirection.ASC : sort.direction());
        }).toList();
    }

    private ReportField.ValueType metricValueType(PlannedMetric metric) {
        return switch (metric.function()) {
            case COUNT, COUNT_DISTINCT -> ReportField.ValueType.INTEGER;
            case SUM, AVG -> ReportField.ValueType.DECIMAL;
            case MIN, MAX -> metric.field().valueType();
        };
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean hasMeaningfulValue(Object value) {
        return value != null && (!(value instanceof String text) || !text.isBlank());
    }

    private Filter combineWithAnd(Filter first, Filter second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return new Filter(LogicalOperator.AND, List.of(first, second), null, null, null, List.of());
    }

    private FilterDomain filterDomain(Filter filter, Map<String, PlannedMetric> metrics) {
        if (filter == null) {
            return FilterDomain.NONE;
        }
        if (filter.conditions() == null || filter.conditions().isEmpty()) {
            return hasText(filter.field()) && metrics.containsKey(filter.field())
                    ? FilterDomain.AGGREGATE
                    : FilterDomain.ORDINARY;
        }
        val domains = filter.conditions().stream()
                .map(condition -> filterDomain(condition, metrics))
                .filter(domain -> domain != FilterDomain.NONE)
                .collect(Collectors.toSet());
        if (domains.size() > 1) {
            throw new IllegalArgumentException("HAVING cannot mix metric aliases and ordinary report fields");
        }
        return domains.stream().findFirst().orElse(FilterDomain.NONE);
    }

    private enum FilterDomain {
        NONE,
        ORDINARY,
        AGGREGATE
    }

    private static final class Counter {
        private int value;
    }
}
