/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.SourceRow;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.ACCEPTED;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.REJECTED;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.SKIPPED;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.CONTAINS;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.ENDS_WITH;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.EQ;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.IN;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.IS_EMPTY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.IS_NOT_EMPTY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.MATCHES;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.NE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.NOT_IN;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.ConditionOperator.STARTS_WITH;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.LogicalOperator.AND;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.LOOKUP;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.MULTIPLY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.NORMALIZE_CURRENCY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.NORMALIZE_WHITESPACE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.NULL_IF_IN;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.PARSE_DECIMAL;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.PARSE_PERCENT;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.REGEX_EXTRACT;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.REGEX_REPLACE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.ROUND;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.TITLE_CASE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.CONCAT;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.FIRST_NON_BLANK;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.LITERAL;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.CATEGORY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.CURRENCY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.LIST_PRICE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.PRODUCT_DETAILS;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.PRODUCT_NAME;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.VAT_RATE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.column;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.scenario;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationTestFixtures.validScenario;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationEngineAdditionalTest {

    private final TransformationEngine engine = new TransformationEngine(new TransformationScenarioValidator());

    @Test
    void supportsLiteralFirstNonBlankAndConcatSources() {
        val mappings = new ArrayList<>(validScenario().mappings());
        mappings.add(new TransformationScenario.FieldMapping(
                PRODUCT_DETAILS, CONCAT, List.of(column(7), column(8)), null, " / ", List.of()));
        mappings.add(new TransformationScenario.FieldMapping(
                CATEGORY, FIRST_NON_BLANK, List.of(column(7), column(8)), null, null, List.of()));
        val row = row("Vendor", "001", "Vitamin C", "100", "90", "20", "TRY", "", "Vitamins");

        val result = engine.transform(scenario(mappings, List.of()), row);

        assertEquals(ACCEPTED, result.status());
        assertEquals("Vitamins", result.value().productDetails());
        assertEquals("Vitamins", result.value().category());

        val literalMappings = replaceOrAdd(mappings, new TransformationScenario.FieldMapping(
                CATEGORY, LITERAL, List.of(), "Supplements", null, List.of()));
        val literalResult = engine.transform(scenario(literalMappings, List.of()), row);
        assertEquals("Supplements", literalResult.value().category());
    }

    @Test
    void normalizesWhitespaceAndTitleCase() {
        val product = mapping(PRODUCT_NAME, 2,
                step(NORMALIZE_WHITESPACE), step(TITLE_CASE));
        val result = engine.transform(withMapping(product),
                row("Vendor", "001", "  vITAMIN   c COMPLEX ", "100", "90", "20", "TRY", "", ""));

        assertEquals(ACCEPTED, result.status());
        assertEquals("Vitamin C Complex", result.value().productName());
    }

    @Test
    void supportsRegexExtractionAndReplacement() {
        val product = mapping(PRODUCT_NAME, 2,
                new TransformationScenario.TransformationStep(
                        REGEX_EXTRACT, Map.of("pattern", "SKU-(.+)", "group", "1"), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(
                        REGEX_REPLACE, Map.of("pattern", "_", "replacement", " "), Map.of(), List.of()));

        val result = engine.transform(withMapping(product),
                row("Vendor", "001", "SKU-Vitamin_C", "100", "90", "20", "TRY", "", ""));

        assertEquals("Vitamin C", result.value().productName());
    }

    @Test
    void supportsCaseInsensitiveLookup() {
        val product = mapping(PRODUCT_NAME, 2,
                new TransformationScenario.TransformationStep(
                        LOOKUP,
                        Map.of("caseInsensitive", "true", "keepOriginalWhenMissing", "false"),
                        Map.of("vit c", "Vitamin C"),
                        List.of()));

        val result = engine.transform(withMapping(product),
                row("Vendor", "001", "VIT C", "100", "90", "20", "TRY", "", ""));

        assertEquals("Vitamin C", result.value().productName());
    }

    @Test
    void nullIfInCanRejectRequiredField() {
        val product = mapping(PRODUCT_NAME, 2,
                new TransformationScenario.TransformationStep(
                        NULL_IF_IN, Map.of("caseInsensitive", "true"), Map.of(), List.of("N/A")));

        val result = engine.transform(withMapping(product),
                row("Vendor", "001", "n/a", "100", "90", "20", "TRY", "", ""));

        assertEquals(REJECTED, result.status());
        assertNull(result.value());
        assertTrue(result.errors().contains("productName is required"));
    }

    @Test
    void parsesAccountingDecimalThenMultipliesAndRounds() {
        val price = mapping(LIST_PRICE, 3,
                new TransformationScenario.TransformationStep(
                        PARSE_DECIMAL,
                        Map.of("decimalSeparator", ".", "groupingSeparator", ","), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(
                        MULTIPLY, Map.of("factor", "1.10"), Map.of(), List.of()),
                new TransformationScenario.TransformationStep(
                        ROUND, Map.of("scale", "2", "roundingMode", "HALF_UP"), Map.of(), List.of()));

        val result = engine.transform(withMapping(price),
                row("Vendor", "001", "Product", "($1,234.555)", "90", "20", "TRY", "", ""));

        assertEquals(REJECTED, result.status());
        assertTrue(result.errors().contains("listPrice must be present and non-negative"));
    }

    @Test
    void parsesFractionVatAndCustomCurrencyLookup() {
        val vat = mapping(VAT_RATE, 5,
                new TransformationScenario.TransformationStep(
                        PARSE_PERCENT, Map.of("inputMode", "FRACTION"), Map.of(), List.of()));
        val currency = mapping(CURRENCY, 6,
                new TransformationScenario.TransformationStep(
                        NORMALIZE_CURRENCY, Map.of(), Map.of("LIRA", "try"), List.of()));
        val mappings = replaceOrAdd(replaceOrAdd(validScenario().mappings(), vat), currency);

        val result = engine.transform(scenario(mappings, List.of()),
                row("Vendor", "001", "Product", "100", "90", "0.20", "lira", "", ""));

        assertEquals(ACCEPTED, result.status());
        assertEquals(new BigDecimal("20.00"),
                result.value().vatRate().setScale(2, RoundingMode.UNNECESSARY));
        assertEquals("TRY", result.value().currency());
    }

    @Test
    void warnsWhenSalePriceExceedsListPrice() {
        val result = engine.transform(validScenario(),
                row("Vendor", "001", "Product", "90", "100", "20", "TRY", "", ""));

        assertEquals(ACCEPTED, result.status());
        assertEquals(List.of("salePrice is greater than listPrice"), result.warnings());
    }

    @Test
    void accumulatesDraftValidationErrors() {
        val result = engine.transform(validScenario(),
                row("", "001", "Product", "-1", "-2", "101", "UNKNOWN", "", ""));

        assertEquals(REJECTED, result.status());
        assertTrue(result.errors().contains("vendorName is required"));
        assertTrue(result.errors().contains("listPrice must be present and non-negative"));
        assertTrue(result.errors().contains("salePrice must be present and non-negative"));
        assertTrue(result.errors().contains("vatRate must be between 0 and 100"));
        assertTrue(result.errors().contains("currency must be a three-letter uppercase code"));
    }

    @Test
    void convertsTransformationExceptionIntoRejectedRow() {
        val result = engine.transform(validScenario(),
                row("Vendor", "001", "Product", "not-a-price", "90", "20", "TRY", "", ""));

        assertEquals(REJECTED, result.status());
        assertTrue(result.errors().stream().anyMatch(error -> error.startsWith("LIST_PRICE:")));
    }

    @ParameterizedTest
    @MethodSource("matchingConditions")
    void supportsEveryRowFilterOperator(
            String candidate,
            TransformationScenario.ConditionOperator operator,
            String value,
            List<String> values
    ) {
        val condition = new TransformationScenario.RowCondition(column(2), operator, value, values);
        val filter = new TransformationScenario.RowFilter(AND, List.of(condition));
        val scenario = scenario(validScenario().mappings(), List.of(filter));
        val result = engine.transform(scenario,
                row("Vendor", "001", candidate, "100", "90", "20", "TRY", "", ""));

        assertEquals(SKIPPED, result.status());
        assertNull(result.value());
        assertTrue(result.errors().isEmpty());
        assertTrue(result.warnings().isEmpty());
    }

    static Stream<Arguments> matchingConditions() {
        return Stream.of(
                Arguments.of("", IS_EMPTY, null, List.of()),
                Arguments.of("Product", IS_NOT_EMPTY, null, List.of()),
                Arguments.of("TOTAL", EQ, "TOTAL", List.of()),
                Arguments.of("Product", NE, "TOTAL", List.of()),
                Arguments.of("Grand TOTAL", CONTAINS, "TOTAL", List.of()),
                Arguments.of("TOTAL row", STARTS_WITH, "TOTAL", List.of()),
                Arguments.of("row TOTAL", ENDS_WITH, "TOTAL", List.of()),
                Arguments.of("TOTAL 10", MATCHES, "TOTAL \\d+", List.of()),
                Arguments.of("TOTAL", IN, null, List.of("TOTAL", "SUMMARY")),
                Arguments.of("Product", NOT_IN, null, List.of("TOTAL", "SUMMARY"))
        );
    }

    @Test
    void leavesRowAcceptedWhenFilterDoesNotMatch() {
        val condition = new TransformationScenario.RowCondition(column(2), EQ, "TOTAL", List.of());
        val filter = new TransformationScenario.RowFilter(AND, List.of(condition));

        val result = engine.transform(scenario(validScenario().mappings(), List.of(filter)),
                row("Vendor", "001", "Product", "100", "90", "20", "TRY", "", ""));

        assertEquals(ACCEPTED, result.status());
        assertFalse(result.value().productName().isBlank());
    }

    private TransformationScenario withMapping(TransformationScenario.FieldMapping mapping) {
        return scenario(replaceOrAdd(validScenario().mappings(), mapping), List.of());
    }

    private List<TransformationScenario.FieldMapping> replaceOrAdd(
            List<TransformationScenario.FieldMapping> mappings,
            TransformationScenario.FieldMapping replacement
    ) {
        val withoutTarget = mappings.stream()
                .filter(mapping -> mapping.target() != replacement.target())
                .toList();
        return Stream.concat(withoutTarget.stream(), Stream.of(replacement)).toList();
    }

    private TransformationScenario.FieldMapping mapping(
            TransformationScenario.TargetField target,
            int source,
            TransformationScenario.TransformationStep... steps
    ) {
        return new TransformationScenario.FieldMapping(
                target,
                TransformationScenario.SourceStrategy.SINGLE,
                List.of(column(source)), null, null, List.of(steps));
    }

    private TransformationScenario.TransformationStep step(TransformationScenario.Operation operation) {
        return new TransformationScenario.TransformationStep(operation, Map.of(), Map.of(), List.of());
    }

    private SourceRow row(String... values) {
        return new SourceRow(2L, List.of(values));
    }
}
