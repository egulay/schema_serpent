package io.gulay.schemaserpent.mcp.config;

import io.gulay.schemaserpent.mcp.tools.database.VendorPriceReportTools;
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
            SchemaSerpentAssistantTools assistantTools
    ) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(reportTools, assistantTools)
                .build();
    }
}
