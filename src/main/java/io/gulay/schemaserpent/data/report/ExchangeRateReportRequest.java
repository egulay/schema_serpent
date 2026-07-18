/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import java.time.LocalDate;
import java.util.List;

public record ExchangeRateReportRequest(
        List<String> currencies,
        String comparisonCurrency,
        LocalDate dateFrom,
        LocalDate dateTo,
        RateField rateField,
        Granularity granularity,
        List<Metric> metrics
) {
    public ExchangeRateReportRequest {
        currencies = currencies == null ? List.of() : List.copyOf(currencies);
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
    }

    public enum RateField {
        FOREX_BUYING,
        FOREX_SELLING
    }

    public enum Granularity {
        DAILY,
        WEEKLY,
        MONTHLY,
        PERIOD
    }

    public enum Metric {
        FIRST,
        LAST,
        MIN,
        MAX,
        AVG,
        PERCENT_CHANGE
    }
}
