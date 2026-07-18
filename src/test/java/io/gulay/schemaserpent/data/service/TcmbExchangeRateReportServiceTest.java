/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.model.TcmbExchangeRateModel;
import io.gulay.schemaserpent.data.report.ExchangeRateReportRequest;
import io.gulay.schemaserpent.data.repository.TcmbExchangeRateRepository;
import io.gulay.schemaserpent.util.CurrencyConversionCalculator;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Granularity.DAILY;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Granularity.PERIOD;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric.AVG;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric.FIRST;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric.LAST;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric.MAX;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric.MIN;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric.PERCENT_CHANGE;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.RateField.FOREX_BUYING;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.RateField.FOREX_SELLING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TcmbExchangeRateReportServiceTest {
    private final TcmbExchangeRateRepository repository = mock(TcmbExchangeRateRepository.class);
    private TcmbExchangeRateReportService service;

    @BeforeEach
    void setUp() {
        service = new TcmbExchangeRateReportService(repository, new CurrencyConversionCalculator());
    }

    @Test
    void comparesCurrencyThroughSameDateTryRatesAndCalculatesPeriodMetrics() {
        val from = LocalDate.of(2026, 7, 1);
        val to = LocalDate.of(2026, 7, 2);
        val request = request(List.of("eur"), "usd", from, to, FOREX_SELLING, PERIOD,
                List.of(FIRST, LAST, MIN, MAX, AVG, PERCENT_CHANGE));
        when(repository.findAllByCurrenciesAndRateDateBetween(List.of("EUR", "USD"), from, to))
                .thenReturn(List.of(
                        rate("EUR", from, 1, "49", "50"),
                        rate("USD", from, 1, "39", "40"),
                        rate("EUR", to, 1, "53", "54"),
                        rate("USD", to, 1, "41", "42")
                ));

        val result = service.execute(request);

        assertEquals(1, result.rows().size());
        val row = result.rows().get(0);
        assertEquals("EUR", row.currency());
        assertEquals("USD", row.comparisonCurrency());
        assertEquals(2, row.observations());
        assertEquals(new BigDecimal("1.2500000000"), row.metrics().get("FIRST"));
        assertEquals(new BigDecimal("1.2857142857"), row.metrics().get("LAST"));
        assertEquals(new BigDecimal("1.2678571429"), row.metrics().get("AVG"));
        assertEquals(new BigDecimal("2.8571"), row.metrics().get("PERCENT_CHANGE"));
        assertTrue(result.rateMeaning().contains("One unit of currency expressed in USD"));
    }

    @Test
    void producesChartableDailyRowsAndNormalizesQuotedUnits() {
        val date = LocalDate.of(2026, 7, 17);
        val request = request(List.of("JPY"), "TRY", date, date, FOREX_SELLING, DAILY, List.of(LAST));
        when(repository.findAllByCurrenciesAndRateDateBetween(List.of("JPY", "TRY"), date, date))
                .thenReturn(List.of(
                        rate("JPY", date, 100, "28.80", "29.0647"),
                        rate("TRY", date, 1, "1", "1")
                ));

        val result = service.execute(request);

        assertEquals(new BigDecimal("0.2906470000"), result.rows().get(0).metrics().get("LAST"));
        assertEquals(date, result.rows().get(0).periodStart());
        assertEquals(date, result.rows().get(0).periodEnd());
    }

    @Test
    void usesRequestedBuyingFieldAndOmitsDatesWithoutComparisonRate() {
        val from = LocalDate.of(2026, 7, 1);
        val to = LocalDate.of(2026, 7, 2);
        val request = request(List.of("EUR"), "USD", from, to, FOREX_BUYING, DAILY, List.of(LAST));
        when(repository.findAllByCurrenciesAndRateDateBetween(List.of("EUR", "USD"), from, to))
                .thenReturn(List.of(
                        rate("EUR", from, 1, "48", "50"),
                        rate("USD", from, 1, "40", "42"),
                        rate("EUR", to, 1, "51", "54")
                ));

        val result = service.execute(request);

        assertEquals(1, result.rows().size());
        assertEquals(new BigDecimal("1.2000000000"), result.rows().get(0).metrics().get("LAST"));
    }

    @Test
    void returnsEmptyRowsWhenNoStoredObservationsMatch() {
        val date = LocalDate.of(2026, 7, 17);
        val request = request(List.of("EUR"), "TRY", date, date, FOREX_SELLING, PERIOD, List.of(AVG));
        when(repository.findAllByCurrenciesAndRateDateBetween(List.of("EUR", "TRY"), date, date))
                .thenReturn(List.of());

        assertTrue(service.execute(request).rows().isEmpty());
        verify(repository).findAllByCurrenciesAndRateDateBetween(List.of("EUR", "TRY"), date, date);
    }

    @Test
    void validatesCurrencyCountDatesAndRequiredOptions() {
        val date = LocalDate.of(2026, 7, 17);
        val tooManyCurrencies = IntStream.range(0, 11)
                .mapToObj(index -> "A" + (char) ('A' + index) + "Z")
                .toList();

        assertThrows(IllegalArgumentException.class, () -> service.execute(
                request(List.of(), "TRY", date, date, FOREX_SELLING, PERIOD, List.of(AVG))));
        assertThrows(IllegalArgumentException.class, () -> service.execute(
                request(tooManyCurrencies, "TRY", date, date, FOREX_SELLING, PERIOD, List.of(AVG))));
        assertThrows(IllegalArgumentException.class, () -> service.execute(
                request(List.of("USD"), "TRY", date, date.plusDays(366), FOREX_SELLING, PERIOD, List.of(AVG))));
        assertThrows(IllegalArgumentException.class, () -> service.execute(
                request(List.of("USD"), "TRY", date, date, FOREX_SELLING, PERIOD, List.of())));
        assertThrows(IllegalArgumentException.class, () -> service.execute(null));
    }

    private ExchangeRateReportRequest request(
            List<String> currencies,
            String comparisonCurrency,
            LocalDate dateFrom,
            LocalDate dateTo,
            ExchangeRateReportRequest.RateField rateField,
            ExchangeRateReportRequest.Granularity granularity,
            List<ExchangeRateReportRequest.Metric> metrics
    ) {
        return new ExchangeRateReportRequest(
                currencies, comparisonCurrency, dateFrom, dateTo, rateField, granularity, metrics);
    }

    private TcmbExchangeRateModel rate(
            String currency,
            LocalDate date,
            int unit,
            String buying,
            String selling
    ) {
        return TcmbExchangeRateModel.builder()
                .id(UUID.randomUUID())
                .rateDate(date)
                .currencyCode(currency)
                .currencyName(currency)
                .unit(unit)
                .forexBuying(new BigDecimal(buying))
                .forexSelling(new BigDecimal(selling))
                .build();
    }
}
