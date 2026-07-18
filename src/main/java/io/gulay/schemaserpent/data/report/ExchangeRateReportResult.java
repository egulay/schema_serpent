/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record ExchangeRateReportResult(
        ExchangeRateReportRequest request,
        String rateMeaning,
        List<Row> rows
) {
    public ExchangeRateReportResult {
        rows = List.copyOf(rows);
    }

    public record Row(
            String currency,
            String comparisonCurrency,
            LocalDate periodStart,
            LocalDate periodEnd,
            int observations,
            Map<String, BigDecimal> metrics
    ) {
        public Row {
            metrics = Collections.unmodifiableMap(new LinkedHashMap<>(metrics));
        }
    }
}
