/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import io.gulay.schemaserpent.data.report.ReportQueryRequest;
import io.gulay.schemaserpent.data.model.VendorPriceModel;
import lombok.val;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

class JdbcVendorPriceReportRepositoryTest {

    @Test
    void savesImportRelationshipWithoutRepeatingFilenameOrScenario() {
        val jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        when(jdbcTemplate.batchUpdate(anyString(), any(SqlParameterSource[].class))).thenReturn(new int[]{1});
        val repository = new JdbcVendorPriceReportRepository(jdbcTemplate, new ObjectMapper());
        val importId = UUID.randomUUID();
        val price = VendorPriceModel.builder()
                .id(UUID.randomUUID())
                .importId(importId)
                .vendorName("Solgar")
                .vendorProductCode("SOL-1")
                .productName("Vitamin C")
                .listPrice(BigDecimal.TEN)
                .salePrice(BigDecimal.TEN)
                .vatRate(new BigDecimal("20"))
                .currency("TRY")
                .convertedCurrency("TRY")
                .listPriceTry(BigDecimal.TEN)
                .salePriceTry(BigDecimal.TEN)
                .exchangeRateDate(LocalDate.of(2026, 7, 18))
                .exchangeRateValue(BigDecimal.ONE)
                .sourceRowNumber(2)
                .build();
        val sql = ArgumentCaptor.forClass(String.class);
        val parameters = ArgumentCaptor.forClass(SqlParameterSource[].class);

        assertEquals(1, repository.saveAll(List.of(price)));

        verify(jdbcTemplate).batchUpdate(sql.capture(), parameters.capture());
        assertTrue(sql.getValue().contains("import_id"));
        assertFalse(sql.getValue().contains("transformation_scenario"));
        assertFalse(sql.getValue().contains("source_file_name"));
        assertFalse(sql.getValue().contains("source_file_hash,"));
        assertTrue(sql.getValue().contains("existing_import.source_file_hash = current_import.source_file_hash"));
        assertEquals(importId, parameters.getValue()[0].getValue("importId"));
    }

    @Test
    void returnsImportedRowsOnlyForRequestedResumeWindow() {
        val jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        val sql = ArgumentCaptor.forClass(String.class);
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class), eq(Integer.class)))
                .thenReturn(List.of(2, 4));
        val repository = new JdbcVendorPriceReportRepository(jdbcTemplate, new ObjectMapper());

        val rows = repository.findImportedSourceRows("a".repeat(64), 2, 5);

        assertEquals(Set.of(2, 4), rows);
        verify(jdbcTemplate).queryForList(sql.capture(), any(SqlParameterSource.class), eq(Integer.class));
        assertTrue(sql.getValue().contains("JOIN schema_serpent.vendor_price_import"));
        assertTrue(sql.getValue().contains("vpi.source_file_hash"));
    }

    @ParameterizedTest
    @EnumSource(value = ReportQueryRequest.FilterOperator.class, names = {"LIKE", "ILIKE"})
    void usesSingleCharacterPostgresqlEscapeForPatternFilters(ReportQueryRequest.FilterOperator operator) {
        assertEquals(" ESCAPE E'\\\\'", JdbcVendorPriceReportRepository.patternEscapeClause(operator));
    }

    @ParameterizedTest
    @EnumSource(value = ReportQueryRequest.FilterOperator.class, names = {"LIKE", "ILIKE"}, mode = EXCLUDE)
    void omitsPatternEscapeForOtherOperators(ReportQueryRequest.FilterOperator operator) {
        assertEquals("", JdbcVendorPriceReportRepository.patternEscapeClause(operator));
    }
}
