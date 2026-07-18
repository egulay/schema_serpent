/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.TcmbExchangeRateModel;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TcmbExchangeRateRepository {
    int saveAll(List<TcmbExchangeRateModel> rates);

    boolean existsByRateDate(LocalDate rateDate);

    Optional<LocalDate> findLatestRateDateOnOrBefore(LocalDate date);

    Optional<TcmbExchangeRateModel> findByRateDateAndCurrencyCode(LocalDate rateDate, String currencyCode);

    List<TcmbExchangeRateModel> findAllByRateDate(LocalDate rateDate);

    List<TcmbExchangeRateModel> findAllByCurrenciesAndRateDateBetween(
            List<String> currencyCodes,
            LocalDate dateFrom,
            LocalDate dateTo
    );
}
