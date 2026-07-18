/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import io.gulay.schemaserpent.data.model.VendorPriceImportStatus;

import java.time.LocalDate;

public record VendorPriceImportQueryRequest(
        VendorPriceImportStatus status,
        LocalDate dateFrom,
        LocalDate dateTo,
        Boolean hasRejectedRows,
        Integer page,
        Integer size
) {
    public VendorPriceImportQueryRequest {
        page = page == null ? 0 : page;
        size = size == null ? 50 : size;
    }
}
