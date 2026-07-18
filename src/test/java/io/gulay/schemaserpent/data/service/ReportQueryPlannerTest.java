/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.EQ;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.IS_NOT_NULL;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.GT;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.LogicalOperator.AND;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation.AVG;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReportQueryPlannerTest {
    private final ReportQueryPlanner planner = new ReportQueryPlanner();

    @Test
    void acceptsEmptyMcpPlaceholdersOnLogicalGroup() {
        val leaf = new ReportQueryRequest.Filter(
                null, List.of(), "currency", EQ, "TRY", List.of());
        val group = new ReportQueryRequest.Filter(
                AND, List.of(leaf), "", null, null, List.of());
        val request = new ReportQueryRequest(
                ReportQueryRequest.RowMode.ALL,
                List.of("vendorName"),
                List.of(),
                List.of(),
                group,
                null,
                List.of(),
                new ReportQueryRequest.Page(0, 50));

        assertDoesNotThrow(() -> planner.plan(request));
    }

    @Test
    void treatsClaudeLeafShapeAsLeafAndMovesOrdinaryHavingToWhere() {
        val where = new ReportQueryRequest.Filter(
                AND, List.of(), "vendorName", IS_NOT_NULL, "", List.of());
        val having = new ReportQueryRequest.Filter(
                AND, List.of(), "vendorName", IS_NOT_NULL, "", List.of());
        val request = new ReportQueryRequest(
                ReportQueryRequest.RowMode.ALL,
                List.of("vendorName"),
                List.of(new ReportQueryRequest.Metric(AVG, "salePrice", "avgSalePrice")),
                List.of("vendorName"),
                where,
                having,
                List.of(),
                new ReportQueryRequest.Page(0, 50));

        val plan = planner.plan(request);

        assertNotNull(plan.where());
        assertNull(plan.having());
    }

    @Test
    void supportsGroupingAndHavingWithConvertedTryValues() {
        val having = new ReportQueryRequest.Filter(
                null, List.of(), "averageSalePriceTry", GT, 100, List.of());
        val request = new ReportQueryRequest(
                ReportQueryRequest.RowMode.ALL,
                List.of("currency", "convertedCurrency"),
                List.of(new ReportQueryRequest.Metric(AVG, "salePriceTry", "averageSalePriceTry")),
                List.of("currency", "convertedCurrency"),
                null,
                having,
                List.of(),
                new ReportQueryRequest.Page(0, 50));

        assertDoesNotThrow(() -> planner.plan(request));
    }
}
