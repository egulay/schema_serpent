/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.model;

import jakarta.validation.Validation;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class VendorPriceImportModelValidationTest {
    @Test
    void acceptsValidProcessingImport() {
        val model = VendorPriceImportModel.builder()
                .id(UUID.randomUUID())
                .sourceFileName("vendor-prices.csv")
                .status(VendorPriceImportStatus.PROCESSING)
                .startedAt(OffsetDateTime.now(ZoneOffset.UTC))
                .totalRows(0L)
                .insertedRows(0L)
                .duplicateRows(0L)
                .rejectedRows(0L)
                .skippedRows(0L)
                .build();

        assertTrue(violations(model).isEmpty());
    }

    @Test
    void validatesFileMetadataStatusCountersAndDestination() {
        val model = VendorPriceImportModel.builder()
                .sourceFileName(" ")
                .sourceFileHash("invalid")
                .sourceFormat("PDF")
                .sourceFileSize(-1L)
                .durationMs(-1L)
                .transformationScenario(Map.of("confidence", 0.95))
                .totalRows(-1L)
                .insertedRows(-1L)
                .duplicateRows(-1L)
                .rejectedRows(-1L)
                .skippedRows(-1L)
                .destinationFileName("x".repeat(4097))
                .build();

        val properties = violations(model).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());

        assertTrue(properties.containsAll(java.util.Set.of(
                "sourceFileName", "sourceFileHash", "sourceFormat", "sourceFileSize", "status",
                "startedAt", "durationMs", "totalRows", "insertedRows", "duplicateRows",
                "rejectedRows", "skippedRows", "destinationFileName")));
    }

    @Test
    void mapsLazyOneToManyImportRelationship() throws Exception {
        val children = VendorPriceImportModel.class.getDeclaredField("prices").getAnnotation(OneToMany.class);
        val parent = VendorPriceModel.class.getDeclaredField("importExecution").getAnnotation(ManyToOne.class);

        assertEquals("importExecution", children.mappedBy());
        assertEquals(FetchType.LAZY, children.fetch());
        assertEquals(FetchType.LAZY, parent.fetch());
    }

    private java.util.Set<jakarta.validation.ConstraintViolation<VendorPriceImportModel>> violations(
            VendorPriceImportModel model
    ) {
        try (val factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator().validate(model);
        }
    }
}
