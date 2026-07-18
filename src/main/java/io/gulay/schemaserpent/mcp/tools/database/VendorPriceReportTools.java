/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.data.report.ReportPage;
import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import io.gulay.schemaserpent.data.service.VendorPriceReportService;
import io.gulay.schemaserpent.mcp.prompt.SchemaSerpentPrompts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Component
@Slf4j
@RequiredArgsConstructor
public class VendorPriceReportTools {

    private final VendorPriceReportService reportService;

    @Tool(
            name = "vendor_price_report",
            description = SchemaSerpentPrompts.VENDOR_PRICE_REPORT_TOOL_DESCRIPTION
    )
    public ReportPage report(
    @ToolParam(description = SchemaSerpentPrompts.VENDOR_PRICE_REPORT_REQUEST_DESCRIPTION)
            ReportQueryRequest request
    ) {
        log.info("MCP tool called: vendor_price_report, request={}", request);
        try {
            val reportPage = reportService.execute(request);
            log.info("MCP tool completed: vendor_price_report, rows={}, totalRows={}",
                    reportPage.rows().size(), reportPage.page().totalRows());
            return reportPage;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: vendor_price_report\n{}", asString(exception));
            throw exception;
        }
    }
}
