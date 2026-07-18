/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.integration.tcmb;

import java.math.BigDecimal;

public record TcmbExchangeRate(
        String currencyCode,
        String currencyName,
        int unit,
        BigDecimal forexBuying,
        BigDecimal forexSelling,
        BigDecimal banknoteBuying,
        BigDecimal banknoteSelling
) {
}
