/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data;

import lombok.val;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaDdlTest {
    @Test
    void storesOriginalAndConvertedCurrencyWithDatabaseConstraints() throws Exception {
        val resource = getClass().getClassLoader().getResourceAsStream("schema-serpent.sql");
        assertNotNull(resource);
        try (resource) {
            val ddl = new String(resource.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(ddl.contains("converted_currency       VARCHAR(3)     NOT NULL"));
            assertTrue(ddl.contains("CHECK (converted_currency = 'TRY')"));
            assertTrue(ddl.contains("fk_vendor_price_exchange_rate"));
            assertTrue(ddl.contains("fk_vendor_price_converted_exchange_rate"));
        }
    }

    @Test
    void namesTcmbAuditTimestampImportedAt() throws Exception {
        val resource = getClass().getClassLoader().getResourceAsStream("schema-serpent.sql");
        assertNotNull(resource);
        try (resource) {
            val ddl = new String(resource.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(ddl.contains("imported_at              TIMESTAMPTZ"));
            assertFalse(ddl.contains("created_at"));
        }
    }

    @Test
    void storesImportLifecycleOnceAndRelatesVendorRowsToIt() throws Exception {
        val resource = getClass().getClassLoader().getResourceAsStream("schema-serpent.sql");
        assertNotNull(resource);
        try (resource) {
            val ddl = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            val vendorTable = ddl.substring(ddl.indexOf("CREATE TABLE schema_serpent.vendor_price ("),
                    ddl.indexOf("CREATE INDEX ix_tcmb_exchange_rate_currency_history"));

            assertTrue(ddl.contains("CREATE TABLE schema_serpent.vendor_price_import"));
            assertTrue(ddl.contains("started_at               TIMESTAMPTZ"));
            assertTrue(ddl.contains("finished_at              TIMESTAMPTZ"));
            assertTrue(ddl.contains("duration_ms              BIGINT"));
            assertTrue(ddl.contains("rejected_rows            BIGINT"));
            assertTrue(ddl.contains("transformation_scenario  JSONB"));
            assertTrue(vendorTable.contains("import_id                UUID"));
            assertTrue(vendorTable.contains("fk_vendor_price_import"));
            assertTrue(vendorTable.contains("UNIQUE (import_id, source_row_number)"));
            assertFalse(vendorTable.contains("source_file_name"));
            assertFalse(vendorTable.contains("source_file_hash"));
            assertFalse(vendorTable.contains("transformation_scenario"));
            assertTrue(ddl.contains("CREATE INDEX ix_vendor_price_import_source_hash"));
            assertTrue(ddl.contains("WHERE source_file_hash IS NOT NULL"));
            assertFalse(ddl.contains("CREATE INDEX ix_vendor_price_import_id"));
        }
    }
}
