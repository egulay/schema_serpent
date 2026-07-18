/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.integration.tcmb;

import java.time.LocalDate;
import java.util.List;

public record TcmbExchangeRateBulletin(
        LocalDate rateDate,
        String bulletinNumber,
        List<TcmbExchangeRate> rates
) {
    public TcmbExchangeRateBulletin {
        rates = List.copyOf(rates);
    }
}
