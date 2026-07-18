/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import java.math.BigDecimal;

public record VendorPriceDraft(
        String vendorName,
        String vendorProductCode,
        String productName,
        String productDetails,
        String category,
        BigDecimal listPrice,
        BigDecimal salePrice,
        BigDecimal vatRate,
        String currency
) {
}
