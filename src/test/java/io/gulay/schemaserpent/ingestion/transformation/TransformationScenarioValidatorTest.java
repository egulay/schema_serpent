/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import lombok.val;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.IN;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.IS_EMPTY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.MATCHES;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.LogicalOperator.AND;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.LOOKUP;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.MULTIPLY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.NULL_IF_IN;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.REGEX_EXTRACT;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.ROUND;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.LITERAL;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.SINGLE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.CATEGORY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.PRODUCT_NAME;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.VENDOR_NAME;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.HEADERS;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.column;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.mapping;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.scenario;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.validScenario;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationScenarioValidatorTest {

    private final TransformationScenarioValidator validator = new TransformationScenarioValidator();

    @Test
    void acceptsCompleteScenario() {
        assertDoesNotThrow(() -> validator.validate(validScenario(), HEADERS));
    }

    @Test
    void requiresScenarioAndHeaders() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(null, HEADERS));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(validScenario(), List.of()));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(validScenario(), null));
    }

    @ParameterizedTest
    @MethodSource("invalidConfidences")
    void rejectsConfidenceOutsideInclusiveUnitRange(BigDecimal confidence) {
        val base = validScenario();
        val invalid = new TransformationScenario(
                base.sheetName(), base.headerRow(), base.mappings(), base.rowFilters(), confidence, base.warnings());

        assertThrows(IllegalArgumentException.class, () -> validator.validate(invalid, HEADERS));
    }

    static Stream<BigDecimal> invalidConfidences() {
        return Stream.of(null, new BigDecimal("-0.01"), new BigDecimal("1.01"));
    }

    @Test
    void acceptsConfidenceBoundaries() {
        val base = validScenario();

        Stream.of(BigDecimal.ZERO, BigDecimal.ONE)
                .map(confidence -> new TransformationScenario(
                        null, 1, base.mappings(), List.of(), confidence, List.of()))
                .forEach(scenario -> assertDoesNotThrow(() -> validator.validate(scenario, HEADERS)));
    }

    @Test
    void rejectsMissingAndDuplicateRequiredTargets() {
        val missing = validScenario().mappings().stream()
                .filter(mapping -> mapping.target() != VENDOR_NAME)
                .toList();
        val duplicate = new ArrayList<>(validScenario().mappings());
        duplicate.add(mapping(VENDOR_NAME, 0));

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(scenario(missing, List.of()), HEADERS));
        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(scenario(duplicate, List.of()), HEADERS));
    }

    @Test
    void validatesLiteralAndSingleSourceStrategies() {
        val literalWithoutValue = new TransformationScenario.FieldMapping(
                CATEGORY, LITERAL, List.of(), null, null, List.of());
        val literalWithSource = new TransformationScenario.FieldMapping(
                CATEGORY, LITERAL, List.of(column(0)), "Vitamins", null, List.of());
        val singleWithTwoSources = new TransformationScenario.FieldMapping(
                CATEGORY, SINGLE, List.of(column(0), column(1)), null, null, List.of());

        Stream.of(literalWithoutValue, literalWithSource, singleWithTwoSources)
                .forEach(this::assertInvalidAdditionalMapping);
    }

    @Test
    void validatesSourceIndexAndHeaderName() {
        val outsideRange = new TransformationScenario.FieldMapping(
                CATEGORY, SINGLE, List.of(new TransformationScenario.SourceColumn(99, "Missing")),
                null, null, List.of());
        val mismatchedName = new TransformationScenario.FieldMapping(
                CATEGORY, SINGLE, List.of(new TransformationScenario.SourceColumn(0, "Wrong")),
                null, null, List.of());

        assertInvalidAdditionalMapping(outsideRange);
        assertInvalidAdditionalMapping(mismatchedName);
    }

    @ParameterizedTest
    @MethodSource("invalidSteps")
    void validatesOperationConfiguration(TransformationScenario.TransformationStep step) {
        val base = validScenario();
        val mappings = base.mappings().stream()
                .map(mapping -> mapping.target() == PRODUCT_NAME
                        ? new TransformationScenario.FieldMapping(
                        mapping.target(), mapping.sourceStrategy(), mapping.sources(), null, null, List.of(step))
                        : mapping)
                .toList();

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(scenario(mappings, List.of()), HEADERS));
    }

    static Stream<TransformationScenario.TransformationStep> invalidSteps() {
        return Stream.of(
                new TransformationScenario.TransformationStep(null, Map.of(), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(REGEX_EXTRACT, Map.of("pattern", "["), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(LOOKUP, Map.of(), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(NULL_IF_IN, Map.of(), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(MULTIPLY, Map.of(), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(ROUND, Map.of("scale", ""), Map.of(), List.of())
        );
    }

    @ParameterizedTest
    @MethodSource("invalidFilters")
    void validatesRowFilterConfiguration(TransformationScenario.RowFilter filter) {
        val invalid = scenario(validScenario().mappings(), List.of(filter));

        assertThrows(IllegalArgumentException.class, () -> validator.validate(invalid, HEADERS));
    }

    static Stream<TransformationScenario.RowFilter> invalidFilters() {
        return Stream.of(
                new TransformationScenario.RowFilter(null, List.of(
                        new TransformationScenario.RowCondition(column(0), IS_EMPTY, null, List.of()))),
                new TransformationScenario.RowFilter(AND, List.of()),
                new TransformationScenario.RowFilter(AND, List.of(
                        new TransformationScenario.RowCondition(column(0), null, null, List.of()))),
                new TransformationScenario.RowFilter(AND, List.of(
                        new TransformationScenario.RowCondition(column(0), MATCHES, "[", List.of()))),
                new TransformationScenario.RowFilter(AND, List.of(
                        new TransformationScenario.RowCondition(column(0), IN, null, List.of()))),
                new TransformationScenario.RowFilter(AND, List.of(
                        new TransformationScenario.RowCondition(column(0), IS_EMPTY, "unexpected", List.of())))
        );
    }

    @Test
    void rejectsMoreThanTwentyConditionsPerRowFilter() {
        val condition = new TransformationScenario.RowCondition(column(0), IS_EMPTY, null, List.of());
        val filter = new TransformationScenario.RowFilter(AND,
                Stream.generate(() -> condition).limit(21).toList());

        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(scenario(validScenario().mappings(), List.of(filter)), HEADERS));
    }

    private void assertInvalidAdditionalMapping(TransformationScenario.FieldMapping mapping) {
        val mappings = new ArrayList<>(validScenario().mappings());
        mappings.add(mapping);
        val exception = assertThrows(IllegalArgumentException.class,
                () -> validator.validate(scenario(mappings, List.of()), HEADERS));
        assertTrue(exception.getMessage() != null && !exception.getMessage().isBlank());
    }
}
