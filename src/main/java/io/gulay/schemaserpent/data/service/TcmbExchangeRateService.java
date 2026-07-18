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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Service
@RequiredArgsConstructor
public class TcmbExchangeRateService {
    private static final String TRY = "TRY";
    private static final BigDecimal TRY_RATE = BigDecimal.ONE;

    private final TcmbExchangeRateClient client;
    private final TcmbExchangeRateRepository repository;
    private final CurrencyConversionCalculator calculator;
    private final TcmbExchangeRateProperties properties;
    private final ReentrantLock refreshLock = new ReentrantLock();

    private volatile LocalDate lastFetchAttemptDate;

    public LocalDate refreshLatest() {
        refreshLock.lock();
        try {
            val bulletin = client.fetchLatest();
            val models = models(bulletin);
            repository.saveAll(models);
            lastFetchAttemptDate = LocalDate.now(properties.zoneId());
            log.info("TCMB exchange rates stored: rateDate={}, currencies={}",
                    bulletin.rateDate(), models.size());
            return bulletin.rateDate();
        } finally {
            refreshLock.unlock();
        }
    }

    public LocalDate ensureRatesAvailable(LocalDate requestedDate) {
        if (requestedDate == null) {
            throw new IllegalArgumentException("Exchange-rate date must not be null");
        }
        val today = LocalDate.now(properties.zoneId());
        if (requestedDate.equals(today) && !repository.existsByRateDate(requestedDate)) {
            fetchCurrentRatesWithFallback(requestedDate);
        }
        return repository.findLatestRateDateOnOrBefore(requestedDate)
                .orElseThrow(() -> new IllegalStateException(
                        "No TCMB exchange-rate bulletin is available on or before " + requestedDate));
    }

    public ExchangeRateQuote getRate(String currencyCode, LocalDate requestedDate) {
        val code = normalizeCurrencyCode(currencyCode);
        val effectiveDate = ensureRatesAvailable(requestedDate);
        val rate = repository.findByRateDateAndCurrencyCode(effectiveDate, code)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No TCMB exchange rate is available for " + code + " on " + effectiveDate));
        val quote = quote(requestedDate, rate);
        if (quote.normalizedTryRate() == null) {
            throw new IllegalArgumentException("TCMB ForexSelling rate is unavailable for "
                    + rate.getCurrencyCode() + " on " + rate.getRateDate());
        }
        return quote;
    }

    public List<ExchangeRateQuote> getRates(LocalDate requestedDate) {
        val effectiveDate = ensureRatesAvailable(requestedDate);
        return repository.findAllByRateDate(effectiveDate).stream()
                .map(rate -> quote(requestedDate, rate))
                .toList();
    }

    public CurrencyConversionResult convert(
            BigDecimal amount,
            String sourceCurrency,
            String targetCurrency,
            LocalDate requestedDate
    ) {
        val source = getRate(sourceCurrency, requestedDate);
        val target = getRate(targetCurrency, requestedDate);
        if (!source.effectiveRateDate().equals(target.effectiveRateDate())) {
            throw new IllegalStateException("Source and target currencies must use the same TCMB bulletin");
        }
        val converted = calculator.convert(amount, source.normalizedTryRate(), target.normalizedTryRate());
        return new CurrencyConversionResult(
                amount,
                source.currencyCode(),
                target.currencyCode(),
                converted,
                requestedDate,
                source.effectiveRateDate(),
                source.normalizedTryRate(),
                target.normalizedTryRate(),
                "TCMB_FOREX_SELLING"
        );
    }

    private void fetchCurrentRatesWithFallback(LocalDate requestedDate) {
        refreshLock.lock();
        try {
            if (repository.existsByRateDate(requestedDate)) {
                return;
            }
            if (requestedDate.equals(lastFetchAttemptDate)) {
                return;
            }
            lastFetchAttemptDate = requestedDate;
            try {
                val bulletin = client.fetchLatest();
                val models = models(bulletin);
                repository.saveAll(models);
                log.info("TCMB exchange rates stored during import-time availability check: "
                                + "requestedDate={}, rateDate={}, currencies={}",
                        requestedDate, bulletin.rateDate(), models.size());
            } catch (RuntimeException exception) {
                if (repository.findLatestRateDateOnOrBefore(requestedDate).isEmpty()) {
                    throw exception;
                }
                log.warn("TCMB refresh failed; using the latest stored working-day bulletin for {}\n{}",
                        requestedDate, asString(exception));
            }
        } finally {
            refreshLock.unlock();
        }
    }

    private List<TcmbExchangeRateModel> models(TcmbExchangeRateBulletin bulletin) {
        val tcmbRates = bulletin.rates().stream()
                .map(rate -> model(bulletin, rate));
        return Stream.concat(tcmbRates, Stream.of(tryModel(bulletin))).toList();
    }

    private TcmbExchangeRateModel model(TcmbExchangeRateBulletin bulletin, TcmbExchangeRate rate) {
        return TcmbExchangeRateModel.builder()
                .id(UUID.randomUUID())
                .rateDate(bulletin.rateDate())
                .currencyCode(rate.currencyCode())
                .currencyName(rate.currencyName())
                .unit(rate.unit())
                .forexBuying(rate.forexBuying())
                .forexSelling(rate.forexSelling())
                .banknoteBuying(rate.banknoteBuying())
                .banknoteSelling(rate.banknoteSelling())
                .bulletinNumber(bulletin.bulletinNumber())
                .build();
    }

    private TcmbExchangeRateModel tryModel(TcmbExchangeRateBulletin bulletin) {
        return TcmbExchangeRateModel.builder()
                .id(UUID.randomUUID())
                .rateDate(bulletin.rateDate())
                .currencyCode(TRY)
                .currencyName("TURKISH LIRA")
                .unit(1)
                .forexBuying(TRY_RATE)
                .forexSelling(TRY_RATE)
                .banknoteBuying(TRY_RATE)
                .banknoteSelling(TRY_RATE)
                .bulletinNumber(bulletin.bulletinNumber())
                .build();
    }

    private ExchangeRateQuote quote(LocalDate requestedDate, TcmbExchangeRateModel rate) {
        val normalized = rate.getForexSelling() == null
                ? null
                : calculator.normalizeRate(rate.getForexSelling(), rate.getUnit());
        return new ExchangeRateQuote(
                rate.getCurrencyCode(),
                rate.getCurrencyName(),
                requestedDate,
                rate.getRateDate(),
                rate.getUnit(),
                rate.getForexBuying(),
                rate.getForexSelling(),
                normalized,
                rate.getBulletinNumber()
        );
    }

    private String normalizeCurrencyCode(String currencyCode) {
        if (currencyCode == null || !currencyCode.strip().matches("(?i)^[A-Z]{3}$")) {
            throw new IllegalArgumentException("Currency must be a three-letter code");
        }
        return currencyCode.strip().toUpperCase(Locale.ROOT);
    }

    public record ExchangeRateQuote(
            String currencyCode,
            String currencyName,
            LocalDate requestedDate,
            LocalDate effectiveRateDate,
            int unit,
            BigDecimal forexBuying,
            BigDecimal forexSelling,
            BigDecimal normalizedTryRate,
            String bulletinNumber
    ) {
    }

    public record CurrencyConversionResult(
            BigDecimal sourceAmount,
            String sourceCurrency,
            String targetCurrency,
            BigDecimal convertedAmount,
            LocalDate requestedDate,
            LocalDate effectiveRateDate,
            BigDecimal sourceTryRate,
            BigDecimal targetTryRate,
            String rateType
    ) {
    }
}
