/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.report.ExchangeRateReportRequest;
import io.gulay.schemaserpent.data.report.ExchangeRateReportResult;
import io.gulay.schemaserpent.data.service.TcmbExchangeRateReportService;
import io.gulay.schemaserpent.data.service.TcmbExchangeRateService;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CurrencyConversionToolsTest {
    private final TcmbExchangeRateService service = mock(TcmbExchangeRateService.class);
    private final TcmbExchangeRateReportService reportService = mock(TcmbExchangeRateReportService.class);
    private final TcmbExchangeRateProperties properties = new TcmbExchangeRateProperties(
            URI.create("https://www.tcmb.gov.tr/kurlar/today.xml"),
            Duration.ofSeconds(1), Duration.ofSeconds(1), "Europe/Istanbul");
    private final CurrencyConversionTools tools = new CurrencyConversionTools(service, properties, reportService);

    @Test
    void convertsUsingExplicitDate() {
        val date = LocalDate.of(2026, 7, 17);
        val expected = new TcmbExchangeRateService.CurrencyConversionResult(
                new BigDecimal("10"), "USD", "TRY", new BigDecimal("470.7050"),
                date, date, new BigDecimal("47.0705"), BigDecimal.ONE, "TCMB_FOREX_SELLING");
        when(service.convert(new BigDecimal("10"), "USD", "TRY", date)).thenReturn(expected);

        assertEquals(expected, tools.convertCurrency(new BigDecimal("10"), "USD", "TRY", "2026-07-17"));
    }

    @Test
    void defaultsRateListToIstanbulToday() {
        val today = LocalDate.now(properties.zoneId());
        when(service.getRates(today)).thenReturn(List.of());

        assertEquals(List.of(), tools.exchangeRates(null));
        verify(service).getRates(today);
    }

    @Test
    void rejectsInvalidIsoDate() {
        assertThrows(RuntimeException.class,
                () -> tools.convertCurrency(BigDecimal.TEN, "USD", "TRY", "17/07/2026"));
    }

    @Test
    void delegatesBoundedHistoricalReport() {
        val date = LocalDate.of(2026, 7, 17);
        val request = new ExchangeRateReportRequest(
                List.of("USD"), "TRY", date, date,
                ExchangeRateReportRequest.RateField.FOREX_SELLING,
                ExchangeRateReportRequest.Granularity.PERIOD,
                List.of(ExchangeRateReportRequest.Metric.LAST));
        val expected = new ExchangeRateReportResult(
                request,
                "One unit of currency expressed in TRY",
                List.of(new ExchangeRateReportResult.Row(
                        "USD", "TRY", date, date, 1, Map.of("LAST", new BigDecimal("47.0705")))));
        when(reportService.execute(request)).thenReturn(expected);

        assertEquals(expected, tools.exchangeRateReport(request));
        verify(reportService).execute(request);
    }
}
