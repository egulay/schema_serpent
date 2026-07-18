/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.data.model.VendorPriceImportStatus;
import io.gulay.schemaserpent.data.report.VendorPriceImportDetails;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.data.service.VendorPriceImportService;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VendorPriceImportToolsTest {
    private final VendorPriceImportService service = mock(VendorPriceImportService.class);
    private final VendorPriceImportTools tools = new VendorPriceImportTools(service);

    @Test
    void delegatesPagedImportList() {
        val request = new VendorPriceImportQueryRequest(VendorPriceImportStatus.COMPLETED,
                null, null, false, 0, 10);
        val expected = new VendorPriceImportPage(List.of(),
                new VendorPriceImportPage.PageMetadata(0, 10, 0, 0));
        when(service.find(request)).thenReturn(expected);

        assertEquals(expected, tools.imports(request));
        verify(service).find(request);
    }

    @Test
    void delegatesImportDetailsAndPropagatesFailures() {
        val importId = UUID.randomUUID();
        val summary = new VendorPriceImportPage.ImportSummary(
                importId, "prices.csv", "a".repeat(64), "CSV", 10L,
                VendorPriceImportStatus.PARTIAL,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC), 25L,
                2, 1, 0, 1, 0, null, null, "archived-prices.csv");
        val expected = new VendorPriceImportDetails(summary, Map.of("confidence", 0.9));
        when(service.findById(importId)).thenReturn(expected);

        assertEquals(expected, tools.details(importId));
        verify(service).findById(importId);

        val failureRequest = new VendorPriceImportQueryRequest(null, null, null, null, 0, 10);
        when(service.find(failureRequest)).thenThrow(new IllegalArgumentException("invalid"));
        assertThrows(IllegalArgumentException.class, () -> tools.imports(failureRequest));
    }
}
