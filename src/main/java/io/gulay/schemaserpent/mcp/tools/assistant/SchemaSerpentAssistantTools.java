/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.assistant;

import io.gulay.schemaserpent.mcp.client.AiService;
import io.gulay.schemaserpent.mcp.prompt.SchemaSerpentPrompts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Component
@Slf4j
@RequiredArgsConstructor
public class SchemaSerpentAssistantTools {

    private static final int MAX_REQUEST_LENGTH = 20_000;
    private static final int MAX_SOURCE_SAMPLE_LENGTH = 100_000;
    private static final int MAX_REPORT_RESULT_LENGTH = 250_000;
    private static final int MAX_SCENARIO_LENGTH = 100_000;

    private final AiService aiService;

    @Tool(
            name = "generate_vendor_price_report_request",
            description = """
                    Converts a natural-language vendor-price reporting request into the JSON request accepted
                    by the vendor_price_report tool. Use this when the required filters, grouping, metrics,
                    history/latest mode, sorting, or paging cannot be constructed reliably without assistance.
                    The result is JSON, not SQL.
                    """
    )
    public String generateReportRequest(
            @ToolParam(description = "Natural-language description of the required vendor-price report.")
            String reportingRequest
    ) {
        return execute("generate_vendor_price_report_request", () -> aiService.chat(
                SchemaSerpentPrompts.REPORT_QUERY_SYSTEM_PROMPT,
                SchemaSerpentPrompts.reportQuery(limited(
                        reportingRequest, "reportingRequest", MAX_REQUEST_LENGTH))
        ));
    }

    @Tool(
            name = "explain_vendor_price_report",
            description = """
                    Converts a vendor_price_report result into a concise human-readable answer while respecting
                    pagination and currency boundaries. Use after obtaining report data when a narrative or
                    summary is needed.
                    """
    )
    public String explainReport(
            @ToolParam(description = "The user's original reporting question.") String originalRequest,
            @ToolParam(description = "Complete JSON returned by vendor_price_report, including page metadata.")
            String reportJson
    ) {
        return execute("explain_vendor_price_report", () -> aiService.chat(
                SchemaSerpentPrompts.REPORT_RESULT_SYSTEM_PROMPT,
                SchemaSerpentPrompts.reportResult(
                        limited(originalRequest, "originalRequest", MAX_REQUEST_LENGTH),
                        limited(reportJson, "reportJson", MAX_REPORT_RESULT_LENGTH))
        ));
    }

    @Tool(
            name = "generate_vendor_file_mapping_scenario",
            description = """
                    Generates a JSON transformation scenario that maps representative CSV, TSV, XLS, or XLSX
                    vendor-file data into the Schema Serpent target fields. Supply headers and a small set of
                    representative rows, not an entire file. The result is JSON and contains no executable code.
                    """
    )
    public String generateImportMapping(
            @ToolParam(description = "Original source file name, including its supported extension.")
            String fileName,
            @ToolParam(description = "JSON containing source headers and representative source rows.")
            String sourceDataJson
    ) {
        return execute("generate_vendor_file_mapping_scenario", () -> aiService.chat(
                SchemaSerpentPrompts.IMPORT_MAPPING_SYSTEM_PROMPT,
                SchemaSerpentPrompts.importMapping(
                        limited(fileName, "fileName", MAX_REQUEST_LENGTH),
                        limited(sourceDataJson, "sourceDataJson", MAX_SOURCE_SAMPLE_LENGTH))
        ));
    }

    @Tool(
            name = "validate_vendor_file_mapping_scenario",
            description = """
                    Reviews a proposed vendor-file transformation scenario against source headers and sample
                    rows. Returns JSON containing valid, errors, warnings, and correctedScenario.
                    """
    )
    public String validateImportMapping(
            @ToolParam(description = "JSON containing source headers and representative source rows.")
            String sourceDataJson,
            @ToolParam(description = "Proposed transformation scenario JSON.") String scenarioJson
    ) {
        return execute("validate_vendor_file_mapping_scenario", () -> aiService.chat(
                SchemaSerpentPrompts.TRANSFORMATION_VALIDATION_SYSTEM_PROMPT,
                SchemaSerpentPrompts.validateTransformation(
                        limited(sourceDataJson, "sourceDataJson", MAX_SOURCE_SAMPLE_LENGTH),
                        limited(scenarioJson, "scenarioJson", MAX_SCENARIO_LENGTH))
        ));
    }

    private <T> T execute(String toolName, Supplier<T> operation) {
        log.info("MCP tool called: {}", toolName);
        try {
            val response = operation.get();
            log.info("MCP tool completed: {}", toolName);
            return response;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: {}\n{}", toolName, asString(exception));
            throw exception;
        }
    }

    private String limited(String value, String name, int maximumLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be null or blank");
        }
        if (value.length() > maximumLength) {
            throw new IllegalArgumentException(name + " exceeds the maximum length of " + maximumLength);
        }
        return value;
    }
}
