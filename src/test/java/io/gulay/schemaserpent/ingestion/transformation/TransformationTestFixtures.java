/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.NORMALIZE_CURRENCY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.PARSE_DECIMAL;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.Operation.PARSE_PERCENT;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.SourceStrategy.SINGLE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.CURRENCY;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.LIST_PRICE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.PRODUCT_NAME;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.SALE_PRICE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.VAT_RATE;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.VENDOR_NAME;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.TargetField.VENDOR_PRODUCT_CODE;

final class TransformationTestFixtures {

    static final List<String> HEADERS = List.of(
            "Vendor", "Code", "Product", "List", "Sale", "VAT", "Currency", "Details", "Category");

    private TransformationTestFixtures() {
    }

    static TransformationScenario validScenario() {
        return scenario(List.of(
                mapping(VENDOR_NAME, 0),
                mapping(VENDOR_PRODUCT_CODE, 1),
                mapping(PRODUCT_NAME, 2),
                mapping(LIST_PRICE, 3, step(PARSE_DECIMAL)),
                mapping(SALE_PRICE, 4, step(PARSE_DECIMAL)),
                mapping(VAT_RATE, 5, new TransformationScenario.TransformationStep(
                        PARSE_PERCENT, Map.of("inputMode", "PERCENT"), Map.of(), List.of())),
                mapping(CURRENCY, 6, step(NORMALIZE_CURRENCY))
        ), List.of());
    }

    static TransformationScenario scenario(
            List<TransformationScenario.FieldMapping> mappings,
            List<TransformationScenario.RowFilter> filters
    ) {
        return new TransformationScenario(null, 1, mappings, filters, new BigDecimal("0.95"), List.of());
    }

    static TransformationScenario.FieldMapping mapping(
            TransformationScenario.TargetField target,
            int sourceIndex,
            TransformationScenario.TransformationStep... steps
    ) {
        return new TransformationScenario.FieldMapping(
                target,
                SINGLE,
                List.of(column(sourceIndex)),
                null,
                null,
                List.of(steps));
    }

    static TransformationScenario.SourceColumn column(int index) {
        return new TransformationScenario.SourceColumn(index, HEADERS.get(index));
    }

    static TransformationScenario.TransformationStep step(TransformationScenario.Operation operation) {
        return new TransformationScenario.TransformationStep(operation, Map.of(), Map.of(), List.of());
    }
}
