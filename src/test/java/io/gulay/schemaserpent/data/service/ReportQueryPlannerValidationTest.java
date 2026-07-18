/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.report.ReportField;
import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation.AVG;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation.SUM;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.BETWEEN;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.EQ;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.IN;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.IS_NULL;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.LIKE;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.LogicalOperator.AND;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.SortDirection.DESC;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportQueryPlannerValidationTest {

    private final ReportQueryPlanner planner = new ReportQueryPlanner();

    @Test
    void appliesDefaultsWhenOptionalPropertiesAreAbsent() {
        val plan = planner.plan(request(List.of("vendorName"), null, null, null, null, null, null));

        assertAll(
                () -> assertEquals(ReportQueryRequest.RowMode.ALL, plan.rowMode()),
                () -> assertEquals(List.of(ReportField.VENDOR_NAME), plan.select()),
                () -> assertEquals(0, plan.pageNumber()),
                () -> assertEquals(50, plan.pageSize()),
                () -> assertTrue(plan.metrics().isEmpty()),
                () -> assertTrue(plan.sort().isEmpty()));
    }

    @Test
    void requiresSelectionOrMetric() {
        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(request(null, null, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(null));
    }

    @Test
    void rejectsUnknownAndDuplicateSelectedFields() {
        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(request(List.of("unknown"), null, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(request(List.of("vendorName", "vendorName"), null, null, null, null, null, null)));
    }

    @Test
    void validatesMetricFunctionAliasAndUniqueness() {
        val unsupported = List.of(new ReportQueryRequest.Metric(SUM, "vendorName", "totalVendor"));
        val unsafeAlias = List.of(new ReportQueryRequest.Metric(AVG, "salePrice", "not-safe"));
        val duplicateAlias = List.of(
                new ReportQueryRequest.Metric(AVG, "salePrice", "averagePrice"),
                new ReportQueryRequest.Metric(AVG, "listPrice", "averagePrice"));
        val conflictingAlias = List.of(new ReportQueryRequest.Metric(AVG, "salePrice", "vendorName"));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(null, unsupported, null, null, null, null, null))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(null, unsafeAlias, null, null, null, null, null))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(null, duplicateAlias, null, null, null, null, null))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("vendorName"), conflictingAlias,
                                List.of("vendorName"), null, null, null, null))));
    }

    @Test
    void requiresSelectedFieldsInGroupByWhenMetricsExist() {
        val metrics = List.of(new ReportQueryRequest.Metric(AVG, "salePrice", "averagePrice"));

        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(request(List.of("vendorName"), metrics,
                        List.of("currency"), null, null, null, null)));
    }

    @Test
    void buildsAggregateHavingAndMetricSort() {
        val metrics = List.of(new ReportQueryRequest.Metric(AVG, "salePrice", "averagePrice"));
        val having = leaf("averagePrice", ReportQueryRequest.FilterOperator.GT, 100, null);
        val sort = List.of(new ReportQueryRequest.Sort("averagePrice", DESC));
        val plan = planner.plan(request(List.of("vendorName"), metrics,
                List.of("vendorName"), null, having, sort, new ReportQueryRequest.Page(1, 25)));

        assertAll(
                () -> assertNotNull(plan.having()),
                () -> assertEquals("averagePrice", plan.having().metricAlias()),
                () -> assertEquals(ReportField.ValueType.DECIMAL, plan.having().valueType()),
                () -> assertEquals("averagePrice", plan.sort().get(0).metricAlias()),
                () -> assertEquals(1, plan.pageNumber()),
                () -> assertEquals(25, plan.pageSize()));
    }

    @Test
    void rejectsMixedAggregateAndOrdinaryHavingFilters() {
        val metrics = List.of(new ReportQueryRequest.Metric(AVG, "salePrice", "averagePrice"));
        val having = group(
                leaf("averagePrice", ReportQueryRequest.FilterOperator.GT, 100, null),
                leaf("currency", EQ, "TRY", null));

        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(request(List.of("vendorName"), metrics,
                        List.of("vendorName"), null, having, null, null)));
    }

    @Test
    void validatesFilterShapeAndOperands() {
        val invalidGroup = new ReportQueryRequest.Filter(
                AND, List.of(leaf("currency", EQ, "TRY", null)), "currency", EQ, null, null);
        val missingLeafField = new ReportQueryRequest.Filter(null, null, null, EQ, "TRY", null);
        val nullWithValue = leaf("category", IS_NULL, "unexpected", null);
        val emptyIn = leaf("currency", IN, null, List.of());
        val wrongBetween = leaf("salePrice", BETWEEN, null, List.of(10));
        val missingValue = leaf("currency", EQ, null, null);

        Stream.of(invalidGroup, missingLeafField, nullWithValue, emptyIn, wrongBetween, missingValue)
                .forEach(filter -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("vendorName"), null, null,
                                filter, null, null, null))));
    }

    @Test
    void rejectsUnsupportedOperatorForFieldType() {
        val numericLike = leaf("salePrice", LIKE, "%10%", null);
        val textRange = leaf("vendorName", BETWEEN, null, List.of("A", "Z"));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("salePrice"), null, null,
                                numericLike, null, null, null))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("vendorName"), null, null,
                                textRange, null, null, null))));
    }

    @Test
    void enforcesFilterDepthAndNodeLimits() {
        val leaf = leaf("currency", EQ, "TRY", null);
        val tooDeep = Stream.iterate(leaf, filter -> new ReportQueryRequest.Filter(
                        AND, List.of(filter), null, null, null, null))
                .skip(10)
                .findFirst()
                .orElseThrow();
        val tooMany = new ReportQueryRequest.Filter(
                AND, Stream.generate(() -> leaf).limit(101).toList(), null, null, null, null);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("vendorName"), null, null,
                                tooDeep, null, null, null))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("vendorName"), null, null,
                                tooMany, null, null, null))));
    }

    @Test
    void validatesSortSelection() {
        val valid = planner.plan(request(List.of("vendorName"), null, null, null, null,
                List.of(new ReportQueryRequest.Sort("vendorName", null)), null));
        assertEquals(ReportQueryRequest.SortDirection.ASC, valid.sort().get(0).direction());

        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(request(List.of("vendorName"), null, null, null, null,
                        List.of(new ReportQueryRequest.Sort("currency", null)), null)));
    }

    @Test
    void validatesPageBoundaries() {
        Stream.of(
                        new ReportQueryRequest.Page(-1, 50),
                        new ReportQueryRequest.Page(0, 0),
                        new ReportQueryRequest.Page(0, 501))
                .forEach(page -> assertThrows(IllegalArgumentException.class,
                        () -> planner.plan(request(List.of("vendorName"), null, null,
                                null, null, null, page))));

        val maximum = planner.plan(request(List.of("vendorName"), null, null,
                null, null, null, new ReportQueryRequest.Page(0, 500)));
        assertEquals(500, maximum.pageSize());
    }

    private ReportQueryRequest request(
            List<String> select,
            List<ReportQueryRequest.Metric> metrics,
            List<String> groupBy,
            ReportQueryRequest.Filter where,
            ReportQueryRequest.Filter having,
            List<ReportQueryRequest.Sort> sort,
            ReportQueryRequest.Page page
    ) {
        return new ReportQueryRequest(null, select, metrics, groupBy, where, having, sort, page);
    }

    private ReportQueryRequest.Filter leaf(
            String field,
            ReportQueryRequest.FilterOperator operator,
            Object value,
            List<Object> values
    ) {
        return new ReportQueryRequest.Filter(null, null, field, operator, value, values);
    }

    private ReportQueryRequest.Filter group(ReportQueryRequest.Filter... conditions) {
        return new ReportQueryRequest.Filter(AND, List.of(conditions), null, null, null, null);
    }
}
