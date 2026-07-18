/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.prompt;

import lombok.val;
import org.junit.jupiter.api.Test;

import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaSerpentPromptsTest {

    @Test
    void reportQueryIncludesOriginalRequest() {
        val prompt = SchemaSerpentPrompts.reportQuery("Average price by vendor");

        assertTrue(prompt.contains("Average price by vendor"));
        assertTrue(prompt.contains("ReportQueryRequest"));
    }

    @Test
    void reportResultIncludesQuestionAndJson() {
        val prompt = SchemaSerpentPrompts.reportResult("What is the average?", "{\"rows\":[]}");

        assertTrue(prompt.contains("What is the average?"));
        assertTrue(prompt.contains("{\"rows\":[]}"));
    }

    @Test
    void importMappingIncludesFileAndPreview() {
        val prompt = SchemaSerpentPrompts.importMapping("prices.csv", "{\"headers\":[]}");

        assertTrue(prompt.contains("prices.csv"));
        assertTrue(prompt.contains("{\"headers\":[]}"));
        assertTrue(prompt.contains("representative sample data"));
    }

    @Test
    void repairPromptIncludesEveryFailureContext() {
        val prompt = SchemaSerpentPrompts.repairTransformationScenario(
                "prices.tsv", "preview", "invalid-json", "validation-error");

        Stream.of("prices.tsv", "preview", "invalid-json", "validation-error")
                .forEach(value -> assertTrue(prompt.contains(value)));
    }

    @Test
    void validationPromptIncludesSourceAndScenario() {
        val prompt = SchemaSerpentPrompts.validateTransformation("source", "scenario");

        assertTrue(prompt.contains("source"));
        assertTrue(prompt.contains("scenario"));
    }

    @Test
    void publicPromptFactoriesRejectBlankRequiredArguments() {
        val calls = Stream.<Supplier<String>>of(
                () -> SchemaSerpentPrompts.reportQuery(" "),
                () -> SchemaSerpentPrompts.reportResult(null, "{}"),
                () -> SchemaSerpentPrompts.reportResult("question", ""),
                () -> SchemaSerpentPrompts.importMapping("", "{}"),
                () -> SchemaSerpentPrompts.importMapping("file.csv", null),
                () -> SchemaSerpentPrompts.repairTransformationScenario("file.csv", "preview", "", "error"),
                () -> SchemaSerpentPrompts.validateTransformation("source", " "));

        calls.forEach(call -> assertThrows(IllegalArgumentException.class, call::get));
    }

    @Test
    void systemPromptsContainSafetyAndOutputContracts() {
        assertTrue(SchemaSerpentPrompts.DEFAULT_SYSTEM_PROMPT.contains("untrusted"));
        assertTrue(SchemaSerpentPrompts.REPORT_QUERY_SYSTEM_PROMPT.contains("must never emit SQL"));
        assertTrue(SchemaSerpentPrompts.IMPORT_MAPPING_SYSTEM_PROMPT.contains("Return exactly one JSON object"));
        assertTrue(SchemaSerpentPrompts.TRANSFORMATION_SCENARIO_REPAIR_SYSTEM_PROMPT.contains("complete"));
    }

    @Test
    void reportPromptsDistinguishOriginalAndConvertedCurrencies() {
        val queryPrompt = SchemaSerpentPrompts.REPORT_QUERY_SYSTEM_PROMPT;

        assertTrue(queryPrompt.contains("currency=TRY"));
        assertTrue(queryPrompt.contains("Prices converted to TRY"));
        assertTrue(queryPrompt.contains("GROUP BY currency groups by original currency"));
        assertTrue(queryPrompt.contains("HAVING against listPriceTry or salePriceTry"));
        assertTrue(SchemaSerpentPrompts.REPORT_RESULT_SYSTEM_PROMPT.contains("convertedCurrency is TRY"));
    }

    @Test
    void importToolPromptsDescribeStatusDatesDurationAndRejectedCounts() {
        val listDescription = SchemaSerpentPrompts.VENDOR_PRICE_IMPORTS_TOOL_DESCRIPTION;
        val detailsDescription = SchemaSerpentPrompts.VENDOR_PRICE_IMPORT_DETAILS_TOOL_DESCRIPTION;

        assertTrue(listDescription.contains("PROCESSING"));
        assertTrue(listDescription.contains("which files started"));
        assertTrue(SchemaSerpentPrompts.VENDOR_PRICE_IMPORTS_REQUEST_DESCRIPTION.contains("today's files"));
        assertTrue(listDescription.contains("rejected"));
        assertTrue(detailsDescription.contains("duration in milliseconds"));
        assertTrue(detailsDescription.contains("single generated transformation scenario"));
        assertTrue(detailsDescription.contains("filesystem JSONL"));
    }
}
