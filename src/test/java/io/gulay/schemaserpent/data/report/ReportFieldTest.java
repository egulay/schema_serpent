/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation.AVG;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation.COUNT;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation.SUM;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.BETWEEN;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.ILIKE;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator.JSON_CONTAINS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportFieldTest {

    @ParameterizedTest
    @EnumSource(ReportField.class)
    void resolvesEveryFieldByApiName(ReportField field) {
        assertSame(field, ReportField.fromApiName(field.apiName()));
        assertTrue(field.sql("vp").startsWith("vp.") || field.sql("vp").startsWith("vpi."));
    }

    @Test
    void resolvesImportMetadataThroughParentAlias() {
        assertEquals("vpi.id", ReportField.IMPORT_ID.sql("vp"));
        assertEquals("vpi.source_file_name", ReportField.SOURCE_FILE_NAME.sql("vp"));
        assertEquals("vpi.transformation_scenario", ReportField.TRANSFORMATION_SCENARIO.sql("vp"));
        assertEquals("vpi.source_file_hash", ReportField.SOURCE_FILE_HASH.sql("vp"));
    }

    @Test
    void rejectsUnknownOrNullApiName() {
        assertThrows(IllegalArgumentException.class, () -> ReportField.fromApiName("unknown"));
        assertThrows(IllegalArgumentException.class, () -> ReportField.fromApiName(null));
    }

    @Test
    void exposesExpectedAggregationCapabilities() {
        assertTrue(ReportField.SALE_PRICE.supports(SUM));
        assertTrue(ReportField.SALE_PRICE.supports(AVG));
        assertFalse(ReportField.VENDOR_NAME.supports(SUM));
        assertTrue(ReportField.VENDOR_NAME.supports(COUNT));
        assertFalse(ReportField.TRANSFORMATION_SCENARIO.supports(AVG));
    }

    @Test
    void restrictsOperatorsByValueType() {
        assertAllSupported(ReportField.ValueType.TEXT, ILIKE, true);
        assertAllSupported(ReportField.ValueType.TEXT, BETWEEN, false);
        assertAllSupported(ReportField.ValueType.DECIMAL, BETWEEN, true);
        assertAllSupported(ReportField.ValueType.DECIMAL, ILIKE, false);
        assertAllSupported(ReportField.ValueType.JSON, JSON_CONTAINS, true);
        assertAllSupported(ReportField.ValueType.UUID, BETWEEN, false);
    }

    private void assertAllSupported(
            ReportField.ValueType valueType,
            ReportQueryRequest.FilterOperator operator,
            boolean expected
    ) {
        assertEquals(expected, ReportField.supports(valueType, operator));
    }
}
