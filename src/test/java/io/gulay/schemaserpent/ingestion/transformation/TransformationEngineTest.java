/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.SourceRow;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.ACCEPTED;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.SKIPPED;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TransformationEngineTest {

    private static final List<String> HEADERS = List.of(
            "Brand", "SKU", "Name", "List", "Sale", "VAT", "Currency");

    private final TransformationEngine engine = new TransformationEngine(
            new TransformationScenarioValidator());

    @Test
    void transformsLocalizedPricesVatCurrencyAndAbbreviation() {
        val scenario = scenario(List.of());
        val row = new SourceRow(2L, List.of(
                " Solgar ", "00123", "Vit C", "1.250,50", "999,90", "0,20", "TL"));

        val result = engine.transformPreview(scenario, HEADERS, List.of(row)).get(0);

        assertEquals(ACCEPTED, result.status());
        assertEquals("Solgar", result.value().vendorName());
        assertEquals("00123", result.value().vendorProductCode());
        assertEquals("Vitamin C", result.value().productName());
        assertEquals(new BigDecimal("1250.50"), result.value().listPrice());
        assertEquals(new BigDecimal("999.90"), result.value().salePrice());
        assertEquals(new BigDecimal("20.00"), result.value().vatRate());
        assertEquals("TRY", result.value().currency());
    }

    @Test
    void skipsRowsMatchingScenarioFilter() {
        val filter = new RowFilter(
                LogicalOperator.AND,
                List.of(new RowCondition(column(2), ConditionOperator.EQ, "TOTAL", List.of())));
        val row = new SourceRow(8L, List.of("", "", "TOTAL", "", "", "", ""));

        val result = engine.transformPreview(scenario(List.of(filter)), HEADERS, List.of(row)).get(0);

        assertEquals(SKIPPED, result.status());
    }

    @Test
    void infersStandardGroupingSeparatorWhenScenarioOmitsIt() {
        val baseScenario = scenario(List.of());
        val mappings = baseScenario.mappings().stream()
                .map(mapping -> mapping.target() == TargetField.LIST_PRICE
                        || mapping.target() == TargetField.SALE_PRICE
                        ? new FieldMapping(mapping.target(), mapping.sourceStrategy(), mapping.sources(),
                        mapping.literal(), mapping.separator(), List.of(new TransformationStep(
                        Operation.PARSE_DECIMAL, Map.of("decimalSeparator", "."), Map.of(), List.of())))
                        : mapping)
                .toList();
        val scenario = new TransformationScenario(
                null, 1, mappings, List.of(), new BigDecimal("0.98"), List.of());
        val row = new SourceRow(2L, List.of(
                "VitaWell", "000123", "Vitamin C", "1,250.50", "1,099.90", "0,20", "TL"));

        val result = engine.transformPreview(scenario, HEADERS, List.of(row)).get(0);

        assertEquals(ACCEPTED, result.status());
        assertEquals(new BigDecimal("1250.50"), result.value().listPrice());
        assertEquals(new BigDecimal("1099.90"), result.value().salePrice());
    }

    @Test
    void normalizesCurrencyAsTargetInvariantWhenScenarioOmitsOperation() {
        val baseScenario = scenario(List.of());
        val mappings = baseScenario.mappings().stream()
                .map(mapping -> mapping.target() == TargetField.CURRENCY
                        ? new FieldMapping(mapping.target(), mapping.sourceStrategy(), mapping.sources(),
                        mapping.literal(), mapping.separator(), List.of())
                        : mapping)
                .toList();
        val scenario = new TransformationScenario(
                null, 1, mappings, List.of(), new BigDecimal("0.98"), List.of());
        val row = new SourceRow(2L, List.of(
                "DermaVale", "000124", "Sunscreen", "1.250,50", "999,90", "0,20", "€"));

        val result = engine.transformPreview(scenario, HEADERS, List.of(row)).get(0);

        assertEquals(ACCEPTED, result.status());
        assertEquals("EUR", result.value().currency());
    }

    private TransformationScenario scenario(List<RowFilter> filters) {
        return new TransformationScenario(
                null,
                1,
                List.of(
                        mapping(TargetField.VENDOR_NAME, 0, step(Operation.TRIM)),
                        mapping(TargetField.VENDOR_PRODUCT_CODE, 1, step(Operation.TRIM)),
                        mapping(TargetField.PRODUCT_NAME, 2,
                                new TransformationStep(Operation.LOOKUP,
                                        Map.of("keepOriginalWhenMissing", "true"),
                                        Map.of("Vit C", "Vitamin C"), List.of())),
                        mapping(TargetField.LIST_PRICE, 3, decimalStep()),
                        mapping(TargetField.SALE_PRICE, 4, decimalStep()),
                        mapping(TargetField.VAT_RATE, 5,
                                new TransformationStep(Operation.PARSE_PERCENT,
                                        Map.of("decimalSeparator", ",", "inputMode", "FRACTION"),
                                        Map.of(), List.of()),
                                new TransformationStep(Operation.ROUND,
                                        Map.of("scale", "2"), Map.of(), List.of())),
                        mapping(TargetField.CURRENCY, 6, step(Operation.NORMALIZE_CURRENCY))
                ),
                filters,
                new BigDecimal("0.98"),
                List.of()
        );
    }

    private FieldMapping mapping(TargetField target, int sourceIndex, TransformationStep... steps) {
        return new FieldMapping(
                target,
                SourceStrategy.SINGLE,
                List.of(column(sourceIndex)),
                null,
                null,
                List.of(steps));
    }

    private SourceColumn column(int index) {
        return new SourceColumn(index, HEADERS.get(index));
    }

    private TransformationStep decimalStep() {
        return new TransformationStep(
                Operation.PARSE_DECIMAL,
                Map.of("decimalSeparator", ",", "groupingSeparator", "."),
                Map.of(),
                List.of());
    }

    private TransformationStep step(Operation operation) {
        return new TransformationStep(operation, Map.of(), Map.of(), List.of());
    }
}
