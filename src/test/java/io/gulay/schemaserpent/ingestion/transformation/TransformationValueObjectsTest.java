/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.REJECTED;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.IN;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.LogicalOperator.AND;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.LOOKUP;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.SINGLE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.CATEGORY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationValueObjectsTest {

    @Test
    void normalizesNullCollectionsToEmptyCollections() {
        val scenario = new TransformationScenario(null, null, null, null, BigDecimal.ONE, null);
        val mapping = new TransformationScenario.FieldMapping(CATEGORY, SINGLE, null, null, null, null);
        val step = new TransformationScenario.TransformationStep(LOOKUP, null, null, null);
        val filter = new TransformationScenario.RowFilter(AND, null);
        val condition = new TransformationScenario.RowCondition(null, IN, null, null);
        val rowResult = new TransformationRowResult(1, REJECTED, null, null, null);

        assertTrue(scenario.mappings().isEmpty());
        assertTrue(scenario.rowFilters().isEmpty());
        assertTrue(scenario.warnings().isEmpty());
        assertTrue(mapping.sources().isEmpty());
        assertTrue(mapping.steps().isEmpty());
        assertTrue(step.parameters().isEmpty());
        assertTrue(step.lookup().isEmpty());
        assertTrue(step.values().isEmpty());
        assertTrue(filter.conditions().isEmpty());
        assertTrue(condition.values().isEmpty());
        assertTrue(rowResult.errors().isEmpty());
        assertTrue(rowResult.warnings().isEmpty());
    }

    @Test
    void createsDefensiveCopiesOfCollections() {
        val warnings = new ArrayList<>(List.of("warning"));
        val parameters = new HashMap<String, String>();
        parameters.put("key", "value");
        val scenario = new TransformationScenario(null, 1, List.of(), List.of(), BigDecimal.ONE, warnings);
        val step = new TransformationScenario.TransformationStep(LOOKUP, parameters, parameters, warnings);

        warnings.add("later");
        parameters.put("later", "value");

        assertEquals(List.of("warning"), scenario.warnings());
        assertEquals(1, step.parameters().size());
        assertEquals(1, step.lookup().size());
        assertEquals(List.of("warning"), step.values());
        assertThrows(UnsupportedOperationException.class, () -> scenario.warnings().add("no"));
        assertThrows(UnsupportedOperationException.class, () -> step.parameters().put("no", "no"));
    }
}
