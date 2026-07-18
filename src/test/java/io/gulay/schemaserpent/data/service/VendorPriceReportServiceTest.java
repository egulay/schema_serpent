/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.report.ReportPage;
import io.gulay.schemaserpent.data.report.ReportQueryPlan;
import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import io.gulay.schemaserpent.data.repository.VendorPriceReportRepository;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class VendorPriceReportServiceTest {

    @Test
    void plansRequestAndDelegatesExecutionToRepository() {
        val repository = new CapturingRepository();
        val service = new VendorPriceReportService(new ReportQueryPlanner(), repository);
        val request = new ReportQueryRequest(
                null, List.of("vendorName"), null, null, null, null, null,
                new ReportQueryRequest.Page(0, 10));

        val result = service.execute(request);

        assertSame(repository.response, result);
        assertEquals(10, repository.plan.pageSize());
        assertEquals("vendorName", repository.plan.select().get(0).apiName());
    }

    private static final class CapturingRepository implements VendorPriceReportRepository {
        private final ReportPage response = new ReportPage(
                List.of(new ReportPage.Column("vendorName", io.gulay.schemaserpent.data.report.ReportField.ValueType.TEXT)),
                List.of(Map.of("vendorName", "Solgar")),
                new ReportPage.PageMetadata(0, 10, 1, 1));
        private ReportQueryPlan plan;

        @Override
        public ReportPage execute(ReportQueryPlan queryPlan) {
            plan = queryPlan;
            return response;
        }

        @Override
        public int saveAll(List<VendorPriceModel> prices) {
            return prices.size();
        }

        @Override
        public Set<Integer> findImportedSourceRows(String sourceFileHash, int firstRowNumber, int lastRowNumber) {
            return Set.of();
        }
    }
}
