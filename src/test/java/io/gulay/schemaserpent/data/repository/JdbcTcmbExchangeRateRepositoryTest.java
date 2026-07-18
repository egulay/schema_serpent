/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.TcmbExchangeRateModel;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcTcmbExchangeRateRepositoryTest {
    private final NamedParameterJdbcTemplate jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
    private final JdbcTcmbExchangeRateRepository repository = new JdbcTcmbExchangeRateRepository(jdbcTemplate);

    @Test
    void skipsEmptyBatch() {
        assertEquals(0, repository.saveAll(List.of()));
        verify(jdbcTemplate, never()).batchUpdate(anyString(), any(MapSqlParameterSource[].class));
    }

    @Test
    void upsertsRateBatchAndCountsUnknownSuccess() {
        when(jdbcTemplate.batchUpdate(anyString(), any(MapSqlParameterSource[].class)))
                .thenReturn(new int[]{1, -2});

        assertEquals(2, repository.saveAll(List.of(rate("USD"), rate("EUR"))));
    }

    @Test
    void checksWhetherRateDateExists() {
        when(jdbcTemplate.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(Long.class)))
                .thenReturn(1L, 0L);
        val date = LocalDate.of(2026, 7, 17);

        assertTrue(repository.existsByRateDate(date));
        assertFalse(repository.existsByRateDate(date.minusDays(1)));
    }

    @Test
    void returnsLatestStoredDateOnOrBeforeRequestedDate() {
        val date = LocalDate.of(2026, 7, 17);
        when(jdbcTemplate.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(LocalDate.class)))
                .thenReturn(date)
                .thenReturn(null);

        assertEquals(Optional.of(date), repository.findLatestRateDateOnOrBefore(date));
        assertEquals(Optional.empty(), repository.findLatestRateDateOnOrBefore(date.minusDays(1)));
    }

    private TcmbExchangeRateModel rate(String currency) {
        return TcmbExchangeRateModel.builder()
                .id(UUID.randomUUID())
                .rateDate(LocalDate.of(2026, 7, 17))
                .currencyCode(currency)
                .currencyName(currency)
                .unit(1)
                .forexBuying(new BigDecimal("46.98"))
                .forexSelling(new BigDecimal("47.07"))
                .bulletinNumber("2026/131")
                .build();
    }
}
