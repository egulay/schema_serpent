/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.ai.util.json.schema.JsonSchemaGenerator;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VendorPriceImportToolSchemaTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void listSchemaExposesStatusesAndOptionalFilters() throws NoSuchMethodException {
        val method = VendorPriceImportTools.class.getMethod("imports", VendorPriceImportQueryRequest.class);
        val schema = JsonSchemaGenerator.generateForMethodInput(method);
        val root = objectMapper.readTree(schema);
        val request = root.path("$defs").path("VendorPriceImportQueryRequest");
        val required = request.path("required").toString();

        assertTrue(schema.contains("PROCESSING"));
        assertTrue(schema.contains("COMPLETED"));
        assertTrue(schema.contains("PARTIAL"));
        assertTrue(schema.contains("FAILED"));
        assertFalse(required.contains("status"));
        assertFalse(required.contains("dateFrom"));
        assertFalse(required.contains("dateTo"));
        assertFalse(required.contains("hasRejectedRows"));
    }

    @Test
    void detailsSchemaRequiresImportId() throws NoSuchMethodException {
        val method = VendorPriceImportTools.class.getMethod("details", UUID.class);
        val schema = objectMapper.readTree(JsonSchemaGenerator.generateForMethodInput(method));

        assertTrue(schema.path("required").toString().contains("importId"));
    }
}
