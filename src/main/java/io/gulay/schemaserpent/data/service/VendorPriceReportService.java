/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.report.ReportPage;
import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import io.gulay.schemaserpent.data.repository.VendorPriceReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VendorPriceReportService {
    private final ReportQueryPlanner queryPlanner;
    private final VendorPriceReportRepository reportRepository;

    @Transactional(readOnly = true)
    public ReportPage execute(ReportQueryRequest request) {
        return reportRepository.execute(queryPlanner.plan(request));
    }
}
