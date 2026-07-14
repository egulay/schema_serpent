package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.report.ReportPage;
import io.gulay.schemaserpent.data.report.ReportQueryPlan;

import java.util.List;

public interface VendorPriceReportRepository {
    ReportPage execute(ReportQueryPlan queryPlan);

    int saveAll(List<VendorPriceModel> prices);
}
