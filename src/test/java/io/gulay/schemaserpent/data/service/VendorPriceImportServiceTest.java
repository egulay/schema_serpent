/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.model.VendorPriceImportStatus;
import io.gulay.schemaserpent.data.report.VendorPriceImportDetails;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.data.repository.VendorPriceImportRepository;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VendorPriceImportServiceTest {
    private final VendorPriceImportRepository repository = mock(VendorPriceImportRepository.class);
    private final VendorPriceImportService service = new VendorPriceImportService(repository,
            new TcmbExchangeRateProperties(URI.create("https://www.tcmb.gov.tr/kurlar/today.xml"),
                    Duration.ofSeconds(1), Duration.ofSeconds(1), "Europe/Istanbul"));

    @Test
    void convertsInclusiveIstanbulDatesToTimestampBoundaries() {
        val request = new VendorPriceImportQueryRequest(
                VendorPriceImportStatus.COMPLETED,
                LocalDate.of(2026, 7, 17), LocalDate.of(2026, 7, 18), false, 0, 25);
        when(repository.find(any(), any(), any())).thenReturn(
                new VendorPriceImportPage(List.of(), new VendorPriceImportPage.PageMetadata(0, 25, 0, 0)));
        val from = ArgumentCaptor.forClass(OffsetDateTime.class);
        val to = ArgumentCaptor.forClass(OffsetDateTime.class);

        service.find(request);

        verify(repository).find(any(), from.capture(), to.capture());
        assertEquals(OffsetDateTime.of(2026, 7, 17, 0, 0, 0, 0, ZoneOffset.ofHours(3)), from.getValue());
        assertEquals(OffsetDateTime.of(2026, 7, 19, 0, 0, 0, 0, ZoneOffset.ofHours(3)), to.getValue());
    }

    @Test
    void appliesDefaultPagingAndRejectsUnsafeRanges() {
        val defaults = new VendorPriceImportQueryRequest(null, null, null, null, null, null);
        when(repository.find(any(), any(), any())).thenReturn(
                new VendorPriceImportPage(List.of(), new VendorPriceImportPage.PageMetadata(0, 50, 0, 0)));

        service.find(defaults);

        assertEquals(0, defaults.page());
        assertEquals(50, defaults.size());
        assertThrows(IllegalArgumentException.class,
                () -> service.find(new VendorPriceImportQueryRequest(null, null, null, null, -1, 50)));
        assertThrows(IllegalArgumentException.class,
                () -> service.find(new VendorPriceImportQueryRequest(null, null, null, null, 0, 101)));
        assertThrows(IllegalArgumentException.class,
                () -> service.find(new VendorPriceImportQueryRequest(null,
                        LocalDate.of(2026, 7, 18), LocalDate.of(2026, 7, 17), null, 0, 50)));
        assertThrows(IllegalArgumentException.class,
                () -> service.find(new VendorPriceImportQueryRequest(null,
                        LocalDate.of(2026, 7, 18), null, null, 0, 50)));
        assertThrows(IllegalArgumentException.class,
                () -> service.find(new VendorPriceImportQueryRequest(null,
                        LocalDate.of(2025, 1, 1), LocalDate.of(2026, 7, 18), null, 0, 50)));
    }

    @Test
    void returnsDetailsAndRejectsUnknownImport() {
        val importId = UUID.randomUUID();
        val summary = new VendorPriceImportPage.ImportSummary(
                importId, "prices.csv", "a".repeat(64), "CSV", 100L,
                VendorPriceImportStatus.COMPLETED,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC), 10L,
                1, 1, 0, 0, 0, null, null, "archive-prices.csv");
        val details = new VendorPriceImportDetails(summary, Map.of("confidence", 0.95));
        when(repository.findById(importId)).thenReturn(Optional.of(details));

        assertEquals(details, service.findById(importId));
        assertThrows(IllegalArgumentException.class, () -> service.findById(UUID.randomUUID()));
        assertThrows(IllegalArgumentException.class, () -> service.findById(null));
    }
}
