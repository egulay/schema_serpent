/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.report.VendorPriceImportDetails;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.data.repository.VendorPriceImportRepository;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VendorPriceImportService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_DATE_RANGE_DAYS = 366;

    private final VendorPriceImportRepository repository;
    private final TcmbExchangeRateProperties exchangeRateProperties;

    public VendorPriceImportPage find(VendorPriceImportQueryRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Import query request is required");
        }
        validate(request);
        val zoneId = exchangeRateProperties.zoneId();
        val startedFrom = request.dateFrom() == null
                ? null
                : request.dateFrom().atStartOfDay(zoneId).toOffsetDateTime();
        val startedToExclusive = request.dateTo() == null
                ? null
                : request.dateTo().plusDays(1).atStartOfDay(zoneId).toOffsetDateTime();
        return repository.find(request, startedFrom, startedToExclusive);
    }

    public VendorPriceImportDetails findById(UUID importId) {
        if (importId == null) {
            throw new IllegalArgumentException("Import id is required");
        }
        return repository.findById(importId)
                .orElseThrow(() -> new IllegalArgumentException("Vendor price import does not exist: " + importId));
    }

    private void validate(VendorPriceImportQueryRequest request) {
        if (request.page() < 0) {
            throw new IllegalArgumentException("Import page number must be zero or greater");
        }
        if (request.size() < 1 || request.size() > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Import page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        val dateFrom = request.dateFrom();
        val dateTo = request.dateTo();
        if ((dateFrom == null) != (dateTo == null)) {
            throw new IllegalArgumentException("Import dateFrom and dateTo must be supplied together");
        }
        if (dateFrom != null) {
            if (dateFrom.isAfter(dateTo)) {
                throw new IllegalArgumentException("Import dateFrom must not be after dateTo");
            }
            if (dateFrom.plusDays(MAX_DATE_RANGE_DAYS - 1L).isBefore(dateTo)) {
                throw new IllegalArgumentException("Import date range must not exceed "
                        + MAX_DATE_RANGE_DAYS + " inclusive days");
            }
        }
        validateDate(dateFrom, "dateFrom");
        validateDate(dateTo, "dateTo");
    }

    private void validateDate(LocalDate date, String field) {
        if (date != null && date.isAfter(LocalDate.now(exchangeRateProperties.zoneId()).plusDays(1))) {
            throw new IllegalArgumentException("Import " + field + " must not be more than one day in the future");
        }
    }
}
