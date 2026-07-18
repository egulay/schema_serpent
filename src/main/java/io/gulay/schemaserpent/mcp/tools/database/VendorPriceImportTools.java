/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.data.report.VendorPriceImportDetails;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.data.service.VendorPriceImportService;
import io.gulay.schemaserpent.mcp.prompt.SchemaSerpentPrompts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.UUID;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Component
@Slf4j
@RequiredArgsConstructor
public class VendorPriceImportTools {
    private final VendorPriceImportService importService;

    @Tool(
            name = "vendor_price_imports",
            description = SchemaSerpentPrompts.VENDOR_PRICE_IMPORTS_TOOL_DESCRIPTION
    )
    public VendorPriceImportPage imports(
            @ToolParam(description = SchemaSerpentPrompts.VENDOR_PRICE_IMPORTS_REQUEST_DESCRIPTION)
            VendorPriceImportQueryRequest request
    ) {
        log.info("MCP tool called: vendor_price_imports, request={}", request);
        try {
            val result = importService.find(request);
            log.info("MCP tool completed: vendor_price_imports, rows={}, totalRows={}",
                    result.imports().size(), result.page().totalRows());
            return result;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: vendor_price_imports\n{}", asString(exception));
            throw exception;
        }
    }

    @Tool(
            name = "vendor_price_import_details",
            description = SchemaSerpentPrompts.VENDOR_PRICE_IMPORT_DETAILS_TOOL_DESCRIPTION
    )
    public VendorPriceImportDetails details(
            @ToolParam(description = "UUID returned by vendor_price_imports.") UUID importId
    ) {
        log.info("MCP tool called: vendor_price_import_details, importId={}", importId);
        try {
            val result = importService.findById(importId);
            log.info("MCP tool completed: vendor_price_import_details, importId={}, status={}",
                    importId, result.importSummary().status());
            return result;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: vendor_price_import_details, importId={}\n{}",
                    importId, asString(exception));
            throw exception;
        }
    }
}
