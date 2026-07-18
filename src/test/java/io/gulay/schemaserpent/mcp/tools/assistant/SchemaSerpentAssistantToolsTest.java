/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.assistant;

import io.gulay.schemaserpent.mcp.client.AiService;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaSerpentAssistantToolsTest {

    @Test
    void generatesReportRequestWithSpecializedPrompt() {
        val call = new CapturingAiService();
        val result = new SchemaSerpentAssistantTools(call)
                .generateReportRequest("Average sale price by vendor");

        assertEquals("response-1", result);
        assertTrue(call.systemPrompts.get(0).contains("ReportQueryRequest"));
        assertTrue(call.userPrompts.get(0).contains("Average sale price by vendor"));
    }

    @Test
    void explainsReportWithOriginalQuestionAndJson() {
        val call = new CapturingAiService();
        val result = new SchemaSerpentAssistantTools(call)
                .explainReport("What changed?", "{\"rows\":[]}");

        assertEquals("response-1", result);
        assertTrue(call.systemPrompts.get(0).contains("explain a Schema Serpent report"));
        assertTrue(call.userPrompts.get(0).contains("What changed?"));
        assertTrue(call.userPrompts.get(0).contains("{\"rows\":[]}"));
    }

    @Test
    void generatesAndValidatesImportMappings() {
        val call = new CapturingAiService();
        val tools = new SchemaSerpentAssistantTools(call);

        val generated = tools.generateImportMapping("prices.csv", "{\"headers\":[]}");
        val validated = tools.validateImportMapping("{\"headers\":[]}", "{\"mappings\":[]}");

        assertEquals(2, call.systemPrompts.size());
        assertEquals("response-1", generated);
        assertEquals("response-2", validated);
        assertTrue(call.systemPrompts.get(0).contains("TransformationScenario"));
        assertTrue(call.systemPrompts.get(1).contains("review a proposed file transformation"));
    }

    @Test
    void rejectsBlankInputsBeforeCallingAi() {
        val call = new CapturingAiService();
        val tools = new SchemaSerpentAssistantTools(call);

        assertThrows(IllegalArgumentException.class, () -> tools.generateReportRequest(" "));
        assertThrows(IllegalArgumentException.class, () -> tools.explainReport("question", null));
        assertThrows(IllegalArgumentException.class, () -> tools.generateImportMapping("", "{}"));
        assertThrows(IllegalArgumentException.class, () -> tools.validateImportMapping("{}", ""));
        assertTrue(call.systemPrompts.isEmpty());
    }

    @Test
    void enforcesInputLengthLimitsBeforeCallingAi() {
        val call = new CapturingAiService();
        val tools = new SchemaSerpentAssistantTools(call);

        assertThrows(IllegalArgumentException.class,
                () -> tools.generateReportRequest("x".repeat(20_001)));
        assertThrows(IllegalArgumentException.class,
                () -> tools.generateImportMapping("file.csv", "x".repeat(100_001)));
        assertThrows(IllegalArgumentException.class,
                () -> tools.explainReport("question", "x".repeat(250_001)));
        assertTrue(call.systemPrompts.isEmpty());
    }

    private static final class CapturingAiService implements AiService {
        private final List<String> systemPrompts = new ArrayList<>();
        private final List<String> userPrompts = new ArrayList<>();

        @Override
        public String chat(String systemPrompt, String userPrompt) {
            systemPrompts.add(systemPrompt);
            userPrompts.add(userPrompt);
            return "response-" + systemPrompts.size();
        }
    }
}
