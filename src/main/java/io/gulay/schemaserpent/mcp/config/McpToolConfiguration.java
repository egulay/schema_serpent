/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.config;

import io.gulay.schemaserpent.mcp.tools.database.VendorPriceReportTools;
import io.gulay.schemaserpent.mcp.tools.database.CurrencyConversionTools;
import io.gulay.schemaserpent.mcp.tools.database.VendorPriceImportTools;
import io.gulay.schemaserpent.mcp.tools.assistant.SchemaSerpentAssistantTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class McpToolConfiguration {

    @Bean
    public ToolCallbackProvider schemaSerpentToolCallbackProvider(
            VendorPriceReportTools reportTools,
            VendorPriceImportTools importTools,
            SchemaSerpentAssistantTools assistantTools,
            CurrencyConversionTools currencyConversionTools
    ) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(reportTools, importTools, assistantTools, currencyConversionTools)
                .build();
    }
}
