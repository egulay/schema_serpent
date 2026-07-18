/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import io.gulay.schemaserpent.ingestion.VendorPriceFilePreview;
import io.gulay.schemaserpent.mcp.client.AiService;
import lombok.val;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.FileFormat.CSV;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.VENDOR_NAME;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.HEADERS;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.validScenario;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationScenarioGeneratorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TransformationScenarioValidator validator = new TransformationScenarioValidator();

    @Test
    void parsesValidScenarioAndCanonicalizesSourceIndexFromExactHeaderName() {
        val base = validScenario();
        val mappings = base.mappings().stream()
                .map(mapping -> mapping.target() == VENDOR_NAME
                        ? new TransformationScenario.FieldMapping(
                        mapping.target(), mapping.sourceStrategy(),
                        List.of(new TransformationScenario.SourceColumn(1, "Vendor")),
                        mapping.literal(), mapping.separator(), mapping.steps())
                        : mapping)
                .toList();
        val response = objectMapper.writeValueAsString(new TransformationScenario(
                null, 1, mappings, List.of(), base.confidence(), List.of()));
        val generator = generator((system, user) -> response);

        val scenario = generator.generate(preview());

        assertEquals(0, scenario.mappings().get(0).sources().get(0).index());
        assertEquals("Vendor", scenario.mappings().get(0).sources().get(0).name());
    }

    @Test
    void canonicalizesMissingSourceNameFromValidIndex() {
        val base = validScenario();
        val mappings = base.mappings().stream()
                .map(mapping -> mapping.target() == VENDOR_NAME
                        ? new TransformationScenario.FieldMapping(
                        mapping.target(), mapping.sourceStrategy(),
                        List.of(new TransformationScenario.SourceColumn(0, null)),
                        mapping.literal(), mapping.separator(), mapping.steps())
                        : mapping)
                .toList();
        val response = objectMapper.writeValueAsString(new TransformationScenario(
                null, 1, mappings, List.of(), base.confidence(), List.of()));

        val scenario = generator((system, user) -> response).generate(preview());

        assertEquals("Vendor", scenario.mappings().get(0).sources().get(0).name());
    }

    @Test
    void performsOneStructuralRepairAfterInvalidJson() {
        val responses = List.of("not-json", objectMapper.writeValueAsString(validScenario()));
        val calls = new AtomicInteger();
        val systems = new ArrayList<String>();
        val generator = generator((system, user) -> {
            systems.add(system);
            return responses.get(calls.getAndIncrement());
        });

        val scenario = generator.generate(preview());

        assertEquals(2, calls.get());
        assertEquals(validScenario().mappings().size(), scenario.mappings().size());
        assertTrue(systems.get(1).contains("previous response failed"));
    }

    @Test
    void rejectsRepeatedEmptyOrOversizedResponses() {
        val emptyGenerator = generator((system, user) -> " ");
        val oversizedGenerator = generator((system, user) -> "x".repeat(100_001));

        assertThrows(IllegalArgumentException.class, () -> emptyGenerator.generate(preview()));
        assertThrows(IllegalArgumentException.class, () -> oversizedGenerator.generate(preview()));
    }

    @Test
    void rejectsScenarioWithWrongPreviewMetadataAfterRepairAttempt() {
        val invalid = new TransformationScenario(
                "Wrong Sheet", 2, validScenario().mappings(), List.of(),
                validScenario().confidence(), List.of());
        val response = objectMapper.writeValueAsString(invalid);
        val calls = new AtomicInteger();
        val generator = generator((system, user) -> {
            calls.incrementAndGet();
            return response;
        });

        assertThrows(IllegalArgumentException.class, () -> generator.generate(preview()));
        assertEquals(2, calls.get());
    }

    private TransformationScenarioGenerator generator(AiService aiService) {
        return new TransformationScenarioGenerator(aiService, objectMapper, validator);
    }

    private VendorPriceFilePreview preview() {
        return new VendorPriceFilePreview(
                "prices.csv", CSV, null, 1, HEADERS,
                List.of(new VendorPriceFilePreview.SourceRow(
                        2, List.of("Vendor", "001", "Product", "100", "90", "20", "TRY", "", ""))));
    }
}
