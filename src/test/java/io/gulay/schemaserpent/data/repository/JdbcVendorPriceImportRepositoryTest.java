/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.VendorPriceImportStatus;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.ingestion.ImportResult;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcVendorPriceImportRepositoryTest {
    private final NamedParameterJdbcTemplate jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
    private final JdbcVendorPriceImportRepository repository =
            new JdbcVendorPriceImportRepository(jdbcTemplate, new ObjectMapper());

    @Test
    void startsImportAndStoresScenarioOnceOnParent() {
        when(jdbcTemplate.update(anyString(), any(SqlParameterSource.class))).thenReturn(1);
        val startedAt = OffsetDateTime.now(ZoneOffset.UTC);

        val importId = repository.start("prices.csv", startedAt);
        repository.updateSourceMetadata(importId, "a".repeat(64), "CSV", 123L);
        repository.updateTransformationScenario(importId, Map.of("confidence", 0.95));

        val sql = ArgumentCaptor.forClass(String.class);
        val parameters = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbcTemplate, atLeastOnce()).update(sql.capture(), parameters.capture());
        assertTrue(sql.getAllValues().stream()
                .anyMatch(value -> value.contains("transformation_scenario = CAST(:transformationScenario AS jsonb)")));
        assertEquals(importId, parameters.getAllValues().get(1).getValue("importId"));
        assertEquals("a".repeat(64), parameters.getAllValues().get(1).getValue("sourceFileHash"));
        assertEquals(importId, parameters.getAllValues().get(2).getValue("importId"));
    }

    @Test
    void completesImportWithCountersDurationAndPartialStatus() {
        when(jdbcTemplate.update(anyString(), any(SqlParameterSource.class))).thenReturn(1);
        val importId = UUID.randomUUID();
        val result = new ImportResult("b".repeat(64), 10, 7, 1, 1, 1);
        val finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        val parameters = ArgumentCaptor.forClass(SqlParameterSource.class);

        repository.complete(importId, result, finishedAt, 2500L, "archived-prices.csv");

        verify(jdbcTemplate).update(anyString(), parameters.capture());
        assertEquals(VendorPriceImportStatus.PARTIAL.name(), parameters.getValue().getValue("status"));
        assertEquals(2500L, parameters.getValue().getValue("durationMs"));
        assertEquals(1L, parameters.getValue().getValue("rejectedRows"));
    }

    @Test
    void buildsBoundedStatusDateAndRejectionQuery() {
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Long.class)))
                .thenReturn(2L);
        when(jdbcTemplate.query(anyString(), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<VendorPriceImportPage.ImportSummary>>any()))
                .thenReturn(List.of());
        val request = new VendorPriceImportQueryRequest(
                VendorPriceImportStatus.FAILED,
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 18), true, 1, 20);
        val sql = ArgumentCaptor.forClass(String.class);
        val parameters = ArgumentCaptor.forClass(SqlParameterSource.class);

        val page = repository.find(request,
                OffsetDateTime.of(2026, 7, 1, 0, 0, 0, 0, ZoneOffset.UTC),
                OffsetDateTime.of(2026, 7, 19, 0, 0, 0, 0, ZoneOffset.UTC));

        verify(jdbcTemplate).query(sql.capture(), parameters.capture(),
                org.mockito.ArgumentMatchers.<RowMapper<VendorPriceImportPage.ImportSummary>>any());
        assertTrue(sql.getValue().contains("status = :status"));
        assertTrue(sql.getValue().contains("rejected_rows > 0"));
        assertTrue(sql.getValue().contains("LIMIT :limit OFFSET :offset"));
        assertEquals(20, parameters.getValue().getValue("limit"));
        assertEquals(20L, parameters.getValue().getValue("offset"));
        assertEquals(2L, page.page().totalRows());
    }

    @Test
    void finalizesProcessingRowsDuringStartupRecovery() {
        when(jdbcTemplate.update(anyString(), any(SqlParameterSource.class))).thenReturn(2);
        val finishedAt = OffsetDateTime.now(ZoneOffset.UTC);
        val sql = ArgumentCaptor.forClass(String.class);
        val parameters = ArgumentCaptor.forClass(SqlParameterSource.class);

        val recovered = repository.failProcessingImports(
                finishedAt, "APPLICATION_RESTART", "Application stopped");

        verify(jdbcTemplate).update(sql.capture(), parameters.capture());
        assertEquals(2, recovered);
        assertTrue(sql.getValue().contains("WHERE status = 'PROCESSING'"));
        assertTrue(sql.getValue().contains("EXTRACT(EPOCH"));
        assertEquals("APPLICATION_RESTART", parameters.getValue().getValue("errorType"));
    }
}
