/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.service;

import io.gulay.schemaserpent.data.model.TcmbExchangeRateModel;
import io.gulay.schemaserpent.data.report.ExchangeRateReportRequest;
import io.gulay.schemaserpent.data.report.ExchangeRateReportResult;
import io.gulay.schemaserpent.data.repository.TcmbExchangeRateRepository;
import io.gulay.schemaserpent.util.CurrencyConversionCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.Metric;
import static io.gulay.schemaserpent.data.report.ExchangeRateReportRequest.RateField;

@Slf4j
@Service
@RequiredArgsConstructor
public class TcmbExchangeRateReportService {
    private static final int MAX_CURRENCIES = 10;
    private static final long MAX_DATE_RANGE_DAYS = 365;
    private static final int RATE_SCALE = 10;
    private static final int PERCENT_SCALE = 4;

    private final TcmbExchangeRateRepository repository;
    private final CurrencyConversionCalculator calculator;

    public ExchangeRateReportResult execute(ExchangeRateReportRequest request) {
        val normalized = validateAndNormalize(request);
        val requestedCurrencies = Stream.concat(
                        normalized.currencies().stream(),
                        Stream.of(normalized.comparisonCurrency()))
                .distinct()
                .toList();
        val storedRates = repository.findAllByCurrenciesAndRateDateBetween(
                requestedCurrencies, normalized.dateFrom(), normalized.dateTo());
        val normalizedRates = normalizedRates(storedRates, normalized.rateField());
        val comparisonRates = normalizedRates.stream()
                .filter(rate -> rate.currency().equals(normalized.comparisonCurrency()))
                .collect(Collectors.toMap(NormalizedRate::date, NormalizedRate::value, (first, second) -> second));
        val observations = normalizedRates.stream()
                .filter(rate -> normalized.currencies().contains(rate.currency()))
                .filter(rate -> comparisonRates.containsKey(rate.date()))
                .map(rate -> new Observation(
                        rate.currency(),
                        rate.date(),
                        rate.value().divide(comparisonRates.get(rate.date()), RATE_SCALE, RoundingMode.HALF_UP)))
                .toList();
        val rows = rows(normalized, observations);
        log.info("TCMB exchange-rate report completed: currencies={}, comparisonCurrency={}, "
                        + "dateFrom={}, dateTo={}, granularity={}, rows={}",
                normalized.currencies(), normalized.comparisonCurrency(), normalized.dateFrom(),
                normalized.dateTo(), normalized.granularity(), rows.size());
        return new ExchangeRateReportResult(
                normalized,
                "One unit of currency expressed in " + normalized.comparisonCurrency()
                        + " using normalized TCMB " + normalized.rateField(),
                rows
        );
    }

    private ExchangeRateReportRequest validateAndNormalize(ExchangeRateReportRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Exchange-rate report request must not be null");
        }
        val currencies = request.currencies().stream()
                .map(this::currencyCode)
                .distinct()
                .toList();
        if (currencies.isEmpty() || currencies.size() > MAX_CURRENCIES) {
            throw new IllegalArgumentException("currencies must contain between 1 and " + MAX_CURRENCIES
                    + " distinct currency codes");
        }
        val comparisonCurrency = currencyCode(request.comparisonCurrency());
        if (request.dateFrom() == null || request.dateTo() == null) {
            throw new IllegalArgumentException("dateFrom and dateTo are required");
        }
        val days = ChronoUnit.DAYS.between(request.dateFrom(), request.dateTo());
        if (days < 0 || days > MAX_DATE_RANGE_DAYS) {
            throw new IllegalArgumentException("date range must be ordered and no longer than 366 inclusive days");
        }
        if (request.rateField() == null || request.granularity() == null) {
            throw new IllegalArgumentException("rateField and granularity are required");
        }
        val metrics = request.metrics().stream().distinct().toList();
        if (metrics.isEmpty() || metrics.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("metrics must contain at least one supported metric");
        }
        return new ExchangeRateReportRequest(
                currencies,
                comparisonCurrency,
                request.dateFrom(),
                request.dateTo(),
                request.rateField(),
                request.granularity(),
                metrics
        );
    }

    private List<NormalizedRate> normalizedRates(List<TcmbExchangeRateModel> rates, RateField rateField) {
        return rates.stream()
                .map(rate -> normalizedRate(rate, rateField))
                .flatMap(java.util.Optional::stream)
                .toList();
    }

    private java.util.Optional<NormalizedRate> normalizedRate(TcmbExchangeRateModel rate, RateField rateField) {
        val quoted = switch (rateField) {
            case FOREX_BUYING -> rate.getForexBuying();
            case FOREX_SELLING -> rate.getForexSelling();
        };
        return quoted == null
                ? java.util.Optional.empty()
                : java.util.Optional.of(new NormalizedRate(
                        rate.getCurrencyCode(), rate.getRateDate(), calculator.normalizeRate(quoted, rate.getUnit())));
    }

    private List<ExchangeRateReportResult.Row> rows(
            ExchangeRateReportRequest request,
            List<Observation> observations
    ) {
        val grouped = observations.stream()
                .collect(Collectors.groupingBy(observation -> new ReportKey(
                        observation.currency(), periodStart(observation.date(), request))));
        return grouped.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator
                        .comparing(ReportKey::currency)
                        .thenComparing(ReportKey::periodStart)))
                .map(entry -> row(request, entry.getKey(), entry.getValue()))
                .toList();
    }

    private ExchangeRateReportResult.Row row(
            ExchangeRateReportRequest request,
            ReportKey key,
            List<Observation> unsorted
    ) {
        val observations = unsorted.stream().sorted(Comparator.comparing(Observation::date)).toList();
        val values = observations.stream().map(Observation::value).toList();
        val calculated = new LinkedHashMap<String, BigDecimal>();
        request.metrics().forEach(metric -> calculated.put(metric.name(), metric(metric, values)));
        return new ExchangeRateReportResult.Row(
                key.currency(),
                request.comparisonCurrency(),
                key.periodStart(),
                periodEnd(key.periodStart(), request),
                observations.size(),
                calculated
        );
    }

    private BigDecimal metric(Metric metric, List<BigDecimal> values) {
        val first = values.get(0);
        val last = values.get(values.size() - 1);
        return switch (metric) {
            case FIRST -> first;
            case LAST -> last;
            case MIN -> values.stream().min(BigDecimal::compareTo).orElseThrow();
            case MAX -> values.stream().max(BigDecimal::compareTo).orElseThrow();
            case AVG -> values.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(values.size()), RATE_SCALE, RoundingMode.HALF_UP);
            case PERCENT_CHANGE -> last.subtract(first)
                    .divide(first, PERCENT_SCALE + 2, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(PERCENT_SCALE, RoundingMode.HALF_UP);
        };
    }

    private LocalDate periodStart(LocalDate date, ExchangeRateReportRequest request) {
        return switch (request.granularity()) {
            case DAILY -> date;
            case WEEKLY -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTHLY -> date.withDayOfMonth(1);
            case PERIOD -> request.dateFrom();
        };
    }

    private LocalDate periodEnd(LocalDate start, ExchangeRateReportRequest request) {
        val naturalEnd = switch (request.granularity()) {
            case DAILY -> start;
            case WEEKLY -> start.plusDays(6);
            case MONTHLY -> start.with(TemporalAdjusters.lastDayOfMonth());
            case PERIOD -> request.dateTo();
        };
        return naturalEnd.isAfter(request.dateTo()) ? request.dateTo() : naturalEnd;
    }

    private String currencyCode(String value) {
        if (value == null || !value.strip().matches("(?i)^[A-Z]{3}$")) {
            throw new IllegalArgumentException("Currency must be a three-letter code: " + value);
        }
        return value.strip().toUpperCase(Locale.ROOT);
    }

    private record NormalizedRate(String currency, LocalDate date, BigDecimal value) {
    }

    private record Observation(String currency, LocalDate date, BigDecimal value) {
    }

    private record ReportKey(String currency, LocalDate periodStart) {
    }
}
