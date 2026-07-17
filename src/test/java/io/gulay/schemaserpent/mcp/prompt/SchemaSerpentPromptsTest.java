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
}
