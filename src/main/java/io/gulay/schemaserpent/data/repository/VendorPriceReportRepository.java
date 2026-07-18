/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.report.ReportPage;
import io.gulay.schemaserpent.data.report.ReportQueryPlan;

import java.util.List;
import java.util.Set;

public interface VendorPriceReportRepository {
    ReportPage execute(ReportQueryPlan queryPlan);

    int saveAll(List<VendorPriceModel> prices);

    Set<Integer> findImportedSourceRows(String sourceFileHash, int firstRowNumber, int lastRowNumber);
}
