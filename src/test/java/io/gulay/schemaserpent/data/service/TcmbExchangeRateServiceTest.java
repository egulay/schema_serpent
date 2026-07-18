/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.model.TcmbExchangeRateModel;
import io.gulay.schemaserpent.data.repository.TcmbExchangeRateRepository;
import io.gulay.schemaserpent.integration.tcmb.TcmbExchangeRate;
import io.gulay.schemaserpent.integration.tcmb.TcmbExchangeRateBulletin;
import io.gulay.schemaserpent.integration.tcmb.TcmbExchangeRateClient;
import io.gulay.schemaserpent.util.CurrencyConversionCalculator;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TcmbExchangeRateServiceTest {
    private final TcmbExchangeRateClient client = mock(TcmbExchangeRateClient.class);
    private final TcmbExchangeRateRepository repository = mock(TcmbExchangeRateRepository.class);
    private final TcmbExchangeRateProperties properties = new TcmbExchangeRateProperties(
            URI.create("https://www.tcmb.gov.tr/kurlar/today.xml"),
            Duration.ofSeconds(1), Duration.ofSeconds(1), "Europe/Istanbul");
    private TcmbExchangeRateService service;

    @BeforeEach
    void setUp() {
        service = new TcmbExchangeRateService(
                client, repository, new CurrencyConversionCalculator(), properties);
    }

    @Test
    void refreshStoresEveryTcmbCurrencyAndSyntheticTryRate() {
        val date = LocalDate.of(2026, 7, 17);
        when(client.fetchLatest()).thenReturn(bulletin(date));
        val captured = new AtomicReference<List<TcmbExchangeRateModel>>();
        doAnswer(invocation -> {
            captured.set(invocation.getArgument(0));
            return 3;
        }).when(repository).saveAll(any());

        assertEquals(date, service.refreshLatest());
        val rates = captured.get();
        assertEquals(3, rates.size());
        val tryRate = rates.stream().filter(rate -> "TRY".equals(rate.getCurrencyCode())).findFirst().orElseThrow();
        assertEquals(BigDecimal.ONE, tryRate.getForexSelling());
        assertEquals(date, tryRate.getRateDate());
    }

    @Test
    void usesLatestWorkingDayWhenTodayHasNoBulletin() {
        val today = LocalDate.now(properties.zoneId());
        val previousWorkingDay = today.minusDays(1);
        when(repository.existsByRateDate(today)).thenReturn(false);
        when(client.fetchLatest()).thenReturn(bulletin(previousWorkingDay));
        when(repository.findLatestRateDateOnOrBefore(today)).thenReturn(Optional.of(previousWorkingDay));

        assertEquals(previousWorkingDay, service.ensureRatesAvailable(today));
        verify(client).fetchLatest();
        verify(repository).saveAll(any());
    }

    @Test
    void fetchesOnlyOnceForRepeatedSameDayAvailabilityChecks() {
        val today = LocalDate.now(properties.zoneId());
        val previousWorkingDay = today.minusDays(1);
        when(repository.existsByRateDate(today)).thenReturn(false);
        when(client.fetchLatest()).thenReturn(bulletin(previousWorkingDay));
        when(repository.findLatestRateDateOnOrBefore(today)).thenReturn(Optional.of(previousWorkingDay));

        assertEquals(previousWorkingDay, service.ensureRatesAvailable(today));
        assertEquals(previousWorkingDay, service.ensureRatesAvailable(today));

        verify(client).fetchLatest();
    }

    @Test
    void concurrentAvailabilityChecksWaitForTheInProgressRefresh() throws Exception {
        val today = LocalDate.now(properties.zoneId());
        val previousWorkingDay = today.minusDays(1);
        val fetchStarted = new CountDownLatch(1);
        val allowFetchToComplete = new CountDownLatch(1);
        val ratesStored = new AtomicBoolean();
        when(repository.existsByRateDate(today)).thenReturn(false);
        when(repository.findLatestRateDateOnOrBefore(today)).thenAnswer(invocation ->
                ratesStored.get() ? Optional.of(previousWorkingDay) : Optional.empty());
        when(client.fetchLatest()).thenAnswer(invocation -> {
            fetchStarted.countDown();
            assertTrue(allowFetchToComplete.await(5, TimeUnit.SECONDS));
            return bulletin(previousWorkingDay);
        });
        doAnswer(invocation -> {
            ratesStored.set(true);
            return 3;
        }).when(repository).saveAll(any());

        val executor = Executors.newFixedThreadPool(2);
        try {
            val first = executor.submit(() -> service.ensureRatesAvailable(today));
            assertTrue(fetchStarted.await(5, TimeUnit.SECONDS));
            val second = executor.submit(() -> service.ensureRatesAvailable(today));
            allowFetchToComplete.countDown();

            assertEquals(previousWorkingDay, first.get(5, TimeUnit.SECONDS));
            assertEquals(previousWorkingDay, second.get(5, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
        verify(client).fetchLatest();
    }

    @Test
    void doesNotFetchWhenRequestedDateIsAlreadyStored() {
        val today = LocalDate.now(properties.zoneId());
        when(repository.existsByRateDate(today)).thenReturn(true);
        when(repository.findLatestRateDateOnOrBefore(today)).thenReturn(Optional.of(today));

        assertEquals(today, service.ensureRatesAvailable(today));
        verify(client, never()).fetchLatest();
    }

    @Test
    void fallsBackToStoredWorkingDayWhenTcmbIsUnavailable() {
        val today = LocalDate.now(properties.zoneId());
        val previousWorkingDay = today.minusDays(1);
        when(repository.existsByRateDate(today)).thenReturn(false);
        when(client.fetchLatest()).thenThrow(new IllegalStateException("offline"));
        when(repository.findLatestRateDateOnOrBefore(today)).thenReturn(Optional.of(previousWorkingDay));

        assertEquals(previousWorkingDay, service.ensureRatesAvailable(today));
    }

    @Test
    void failsWhenNeitherTcmbNorStoredRatesAreAvailable() {
        val today = LocalDate.now(properties.zoneId());
        when(repository.existsByRateDate(today)).thenReturn(false);
        when(client.fetchLatest()).thenThrow(new IllegalStateException("offline"));
        when(repository.findLatestRateDateOnOrBefore(today)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () -> service.ensureRatesAvailable(today));
    }

    @Test
    void normalizesQuotedUnitWhenReturningRate() {
        val date = LocalDate.of(2026, 7, 17);
        when(repository.findLatestRateDateOnOrBefore(date)).thenReturn(Optional.of(date));
        when(repository.findByRateDateAndCurrencyCode(date, "JPY"))
                .thenReturn(Optional.of(rate(date, "JPY", 100, "29.0647")));

        val quote = service.getRate("jpy", date);

        assertEquals(new BigDecimal("0.2906470000"), quote.normalizedTryRate());
        assertEquals(date, quote.effectiveRateDate());
    }

    @Test
    void convertsForeignCurrenciesThroughTry() {
        val date = LocalDate.of(2026, 7, 17);
        when(repository.findLatestRateDateOnOrBefore(date)).thenReturn(Optional.of(date));
        when(repository.findByRateDateAndCurrencyCode(date, "USD"))
                .thenReturn(Optional.of(rate(date, "USD", 1, "47.0705")));
        when(repository.findByRateDateAndCurrencyCode(date, "EUR"))
                .thenReturn(Optional.of(rate(date, "EUR", 1, "53.8435")));

        val result = service.convert(new BigDecimal("10"), "usd", "EUR", date);

        assertEquals(new BigDecimal("8.7421"), result.convertedAmount());
        assertEquals("TCMB_FOREX_SELLING", result.rateType());
    }

    @Test
    void rejectsUnavailableForexSellingRateAndInvalidCurrencyCode() {
        val date = LocalDate.of(2026, 7, 17);
        when(repository.findLatestRateDateOnOrBefore(date)).thenReturn(Optional.of(date));
        when(repository.findByRateDateAndCurrencyCode(date, "XDR"))
                .thenReturn(Optional.of(rate(date, "XDR", 1, null)));

        assertThrows(IllegalArgumentException.class, () -> service.getRate("XDR", date));
        assertThrows(IllegalArgumentException.class, () -> service.getRate("US", date));
    }

    @Test
    void listsCurrenciesEvenWhenForexSellingIsNotPublished() {
        val date = LocalDate.of(2026, 7, 17);
        when(repository.findLatestRateDateOnOrBefore(date)).thenReturn(Optional.of(date));
        when(repository.findAllByRateDate(date)).thenReturn(List.of(rate(date, "XDR", 1, null)));

        val rates = service.getRates(date);

        assertEquals(1, rates.size());
        assertNull(rates.get(0).normalizedTryRate());
    }

    private TcmbExchangeRateBulletin bulletin(LocalDate date) {
        return new TcmbExchangeRateBulletin(date, "2026/131", List.of(
                new TcmbExchangeRate("USD", "US DOLLAR", 1,
                        new BigDecimal("46.9858"), new BigDecimal("47.0705"), null, null),
                new TcmbExchangeRate("JPY", "JAPANESE YEN", 100,
                        new BigDecimal("28.8735"), new BigDecimal("29.0647"), null, null)
        ));
    }

    private TcmbExchangeRateModel rate(LocalDate date, String code, int unit, String selling) {
        return TcmbExchangeRateModel.builder()
                .rateDate(date)
                .currencyCode(code)
                .currencyName(code)
                .unit(unit)
                .forexSelling(selling == null ? null : new BigDecimal(selling))
                .build();
    }
}
