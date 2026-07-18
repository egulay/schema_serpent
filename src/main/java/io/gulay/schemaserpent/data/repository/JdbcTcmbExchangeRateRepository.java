/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.TcmbExchangeRateModel;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class JdbcTcmbExchangeRateRepository implements TcmbExchangeRateRepository {
    private final NamedParameterJdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public int saveAll(List<TcmbExchangeRateModel> rates) {
        if (rates.isEmpty()) {
            return 0;
        }
        val sql = """
                INSERT INTO schema_serpent.tcmb_exchange_rate (
                    id, rate_date, currency_code, currency_name, unit, forex_buying, forex_selling,
                    banknote_buying, banknote_selling, bulletin_number
                ) VALUES (
                    :id, :rateDate, :currencyCode, :currencyName, :unit, :forexBuying, :forexSelling,
                    :banknoteBuying, :banknoteSelling, :bulletinNumber
                ) ON CONFLICT (rate_date, currency_code) DO UPDATE SET
                    currency_name = EXCLUDED.currency_name,
                    unit = EXCLUDED.unit,
                    forex_buying = EXCLUDED.forex_buying,
                    forex_selling = EXCLUDED.forex_selling,
                    banknote_buying = EXCLUDED.banknote_buying,
                    banknote_selling = EXCLUDED.banknote_selling,
                    bulletin_number = EXCLUDED.bulletin_number
                """;
        val parameters = rates.stream().map(this::parameters).toArray(MapSqlParameterSource[]::new);
        return Arrays.stream(jdbcTemplate.batchUpdate(sql, parameters))
                .map(updateCount -> updateCount < 0 ? 1 : updateCount)
                .sum();
    }

    @Override
    public boolean existsByRateDate(LocalDate rateDate) {
        val parameters = new MapSqlParameterSource("rateDate", rateDate);
        val count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM schema_serpent.tcmb_exchange_rate
                WHERE rate_date = :rateDate
                """, parameters, Long.class);
        return count != null && count > 0;
    }

    @Override
    public Optional<LocalDate> findLatestRateDateOnOrBefore(LocalDate date) {
        val parameters = new MapSqlParameterSource("rateDate", date);
        val result = jdbcTemplate.queryForObject("""
                SELECT MAX(rate_date)
                FROM schema_serpent.tcmb_exchange_rate
                WHERE rate_date <= :rateDate
                """, parameters, LocalDate.class);
        return Optional.ofNullable(result);
    }

    @Override
    public Optional<TcmbExchangeRateModel> findByRateDateAndCurrencyCode(
            LocalDate rateDate,
            String currencyCode
    ) {
        val parameters = new MapSqlParameterSource()
                .addValue("rateDate", rateDate)
                .addValue("currencyCode", currencyCode);
        return jdbcTemplate.query("""
                SELECT id, rate_date, currency_code, currency_name, unit, forex_buying, forex_selling,
                       banknote_buying, banknote_selling, bulletin_number, imported_at
                FROM schema_serpent.tcmb_exchange_rate
                WHERE rate_date = :rateDate AND currency_code = :currencyCode
                """, parameters, this::map).stream().findFirst();
    }

    @Override
    public List<TcmbExchangeRateModel> findAllByRateDate(LocalDate rateDate) {
        val parameters = new MapSqlParameterSource("rateDate", rateDate);
        return jdbcTemplate.query("""
                SELECT id, rate_date, currency_code, currency_name, unit, forex_buying, forex_selling,
                       banknote_buying, banknote_selling, bulletin_number, imported_at
                FROM schema_serpent.tcmb_exchange_rate
                WHERE rate_date = :rateDate
                ORDER BY currency_code
                """, parameters, this::map);
    }

    @Override
    public List<TcmbExchangeRateModel> findAllByCurrenciesAndRateDateBetween(
            List<String> currencyCodes,
            LocalDate dateFrom,
            LocalDate dateTo
    ) {
        if (currencyCodes.isEmpty()) {
            return List.of();
        }
        val parameters = new MapSqlParameterSource()
                .addValue("currencyCodes", currencyCodes)
                .addValue("dateFrom", dateFrom)
                .addValue("dateTo", dateTo);
        return jdbcTemplate.query("""
                SELECT id, rate_date, currency_code, currency_name, unit, forex_buying, forex_selling,
                       banknote_buying, banknote_selling, bulletin_number, imported_at
                FROM schema_serpent.tcmb_exchange_rate
                WHERE currency_code IN (:currencyCodes)
                  AND rate_date BETWEEN :dateFrom AND :dateTo
                ORDER BY rate_date, currency_code
                """, parameters, this::map);
    }

    private MapSqlParameterSource parameters(TcmbExchangeRateModel rate) {
        return new MapSqlParameterSource()
                .addValue("id", rate.getId())
                .addValue("rateDate", rate.getRateDate())
                .addValue("currencyCode", rate.getCurrencyCode())
                .addValue("currencyName", rate.getCurrencyName())
                .addValue("unit", rate.getUnit())
                .addValue("forexBuying", rate.getForexBuying())
                .addValue("forexSelling", rate.getForexSelling())
                .addValue("banknoteBuying", rate.getBanknoteBuying())
                .addValue("banknoteSelling", rate.getBanknoteSelling())
                .addValue("bulletinNumber", rate.getBulletinNumber());
    }

    private TcmbExchangeRateModel map(ResultSet resultSet, int ignoredRowNumber) throws SQLException {
        return TcmbExchangeRateModel.builder()
                .id(resultSet.getObject("id", java.util.UUID.class))
                .rateDate(resultSet.getObject("rate_date", LocalDate.class))
                .currencyCode(resultSet.getString("currency_code"))
                .currencyName(resultSet.getString("currency_name"))
                .unit(resultSet.getInt("unit"))
                .forexBuying(resultSet.getBigDecimal("forex_buying"))
                .forexSelling(resultSet.getBigDecimal("forex_selling"))
                .banknoteBuying(resultSet.getBigDecimal("banknote_buying"))
                .banknoteSelling(resultSet.getBigDecimal("banknote_selling"))
                .bulletinNumber(resultSet.getString("bulletin_number"))
                .importedAt(resultSet.getObject("imported_at", java.time.OffsetDateTime.class))
                .build();
    }
}
