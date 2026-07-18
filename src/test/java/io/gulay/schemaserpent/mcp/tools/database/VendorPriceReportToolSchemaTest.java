/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.ai.util.json.schema.JsonSchemaGenerator;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertFalse;

class VendorPriceReportToolSchemaTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void doesNotRequireValueForNullCheckFilters() throws NoSuchMethodException {
        val method = VendorPriceReportTools.class.getMethod("report", ReportQueryRequest.class);
        val schema = JsonSchemaGenerator.generateForMethodInput(method);
        val root = objectMapper.readTree(schema);
        val filterDefinition = root.path("$defs").path("Filter");
        val required = filterDefinition.path("required");

        assertFalse(required.isArray() && required.toString().contains("\"value\""),
                "Filter.value must remain optional for IS_NULL and IS_NOT_NULL operators");
    }
}
