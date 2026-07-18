/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.VendorPriceImportStatus;
import io.gulay.schemaserpent.data.report.VendorPriceImportDetails;
import io.gulay.schemaserpent.data.report.VendorPriceImportPage;
import io.gulay.schemaserpent.data.report.VendorPriceImportQueryRequest;
import io.gulay.schemaserpent.ingestion.ImportResult;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcVendorPriceImportRepository implements VendorPriceImportRepository {
    private static final String SUMMARY_COLUMNS = """
            id, source_file_name, source_file_hash, source_format, source_file_size, status,
            started_at, finished_at, duration_ms, total_rows, inserted_rows, duplicate_rows,
            rejected_rows, skipped_rows, error_type, error_message, destination_file_name
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public UUID start(String sourceFileName, OffsetDateTime startedAt) {
        val importId = UUID.randomUUID();
        val parameters = new MapSqlParameterSource()
                .addValue("id", importId)
                .addValue("sourceFileName", sourceFileName)
                .addValue("status", VendorPriceImportStatus.PROCESSING.name())
                .addValue("startedAt", startedAt);
        jdbcTemplate.update("""
                INSERT INTO schema_serpent.vendor_price_import (
                    id, source_file_name, status, started_at
                ) VALUES (
                    :id, :sourceFileName, :status, :startedAt
                )
                """, parameters);
        return importId;
    }

    @Override
    public void updateSourceMetadata(
            UUID importId,
            String sourceFileHash,
            String sourceFormat,
            long sourceFileSize
    ) {
        val parameters = new MapSqlParameterSource()
                .addValue("importId", importId)
                .addValue("sourceFileHash", sourceFileHash)
                .addValue("sourceFormat", sourceFormat)
                .addValue("sourceFileSize", sourceFileSize);
        requireUpdated(jdbcTemplate.update("""
                UPDATE schema_serpent.vendor_price_import
                SET source_file_hash = :sourceFileHash,
                    source_format = :sourceFormat,
                    source_file_size = :sourceFileSize
                WHERE id = :importId AND status = 'PROCESSING'
                """, parameters), importId);
    }

    @Override
    public void updateTransformationScenario(UUID importId, Map<String, Object> transformationScenario) {
        val parameters = new MapSqlParameterSource()
                .addValue("importId", importId)
                .addValue("transformationScenario", toJson(transformationScenario));
        requireUpdated(jdbcTemplate.update("""
                UPDATE schema_serpent.vendor_price_import
                SET transformation_scenario = CAST(:transformationScenario AS jsonb)
                WHERE id = :importId AND status = 'PROCESSING'
                """, parameters), importId);
    }

    @Override
    public void updateProgress(UUID importId, ImportResult result) {
        val parameters = resultParameters(importId, result);
        requireUpdated(jdbcTemplate.update("""
                UPDATE schema_serpent.vendor_price_import
                SET total_rows = :totalRows,
                    inserted_rows = :insertedRows,
                    duplicate_rows = :duplicateRows,
                    rejected_rows = :rejectedRows,
                    skipped_rows = :skippedRows
                WHERE id = :importId AND status = 'PROCESSING'
                """, parameters), importId);
    }

    @Override
    public void complete(
            UUID importId,
            ImportResult result,
            OffsetDateTime finishedAt,
            long durationMs,
            String destinationFileName
    ) {
        val status = result.rejectedRows() > 0
                ? VendorPriceImportStatus.PARTIAL
                : VendorPriceImportStatus.COMPLETED;
        val parameters = resultParameters(importId, result)
                .addValue("sourceFileHash", result.sourceFileHash())
                .addValue("status", status.name())
                .addValue("finishedAt", finishedAt)
                .addValue("durationMs", durationMs)
                .addValue("destinationFileName", destinationFileName);
        requireUpdated(jdbcTemplate.update("""
                UPDATE schema_serpent.vendor_price_import
                SET source_file_hash = COALESCE(source_file_hash, :sourceFileHash),
                    status = :status,
                    finished_at = :finishedAt,
                    duration_ms = :durationMs,
                    total_rows = :totalRows,
                    inserted_rows = :insertedRows,
                    duplicate_rows = :duplicateRows,
                    rejected_rows = :rejectedRows,
                    skipped_rows = :skippedRows,
                    error_type = NULL,
                    error_message = NULL,
                    destination_file_name = :destinationFileName
                WHERE id = :importId
                """, parameters), importId);
    }

    @Override
    public void fail(
            UUID importId,
            OffsetDateTime finishedAt,
            long durationMs,
            String errorType,
            String errorMessage,
            String destinationFileName
    ) {
        val parameters = new MapSqlParameterSource()
                .addValue("importId", importId)
                .addValue("status", VendorPriceImportStatus.FAILED.name())
                .addValue("finishedAt", finishedAt)
                .addValue("durationMs", durationMs)
                .addValue("errorType", errorType)
                .addValue("errorMessage", errorMessage)
                .addValue("destinationFileName", destinationFileName);
        requireUpdated(jdbcTemplate.update("""
                UPDATE schema_serpent.vendor_price_import
                SET status = :status,
                    finished_at = :finishedAt,
                    duration_ms = :durationMs,
                    error_type = :errorType,
                    error_message = :errorMessage,
                    destination_file_name = :destinationFileName
                WHERE id = :importId
                """, parameters), importId);
    }

    @Override
    public int failProcessingImports(OffsetDateTime finishedAt, String errorType, String errorMessage) {
        val parameters = new MapSqlParameterSource()
                .addValue("status", VendorPriceImportStatus.FAILED.name())
                .addValue("finishedAt", finishedAt)
                .addValue("errorType", errorType)
                .addValue("errorMessage", errorMessage);
        return jdbcTemplate.update("""
                UPDATE schema_serpent.vendor_price_import
                SET status = :status,
                    finished_at = :finishedAt,
                    duration_ms = GREATEST(0,
                        FLOOR(EXTRACT(EPOCH FROM (:finishedAt - started_at)) * 1000)::BIGINT),
                    error_type = :errorType,
                    error_message = :errorMessage,
                    destination_file_name = NULL
                WHERE status = 'PROCESSING'
                """, parameters);
    }

    @Override
    public VendorPriceImportPage find(
            VendorPriceImportQueryRequest request,
            OffsetDateTime startedFrom,
            OffsetDateTime startedToExclusive
    ) {
        val parameters = new MapSqlParameterSource();
        val where = new StringBuilder(" WHERE 1 = 1");
        if (request.status() != null) {
            where.append(" AND status = :status");
            parameters.addValue("status", request.status().name());
        }
        if (startedFrom != null) {
            where.append(" AND started_at >= :startedFrom");
            parameters.addValue("startedFrom", startedFrom);
        }
        if (startedToExclusive != null) {
            where.append(" AND started_at < :startedToExclusive");
            parameters.addValue("startedToExclusive", startedToExclusive);
        }
        if (request.hasRejectedRows() != null) {
            where.append(request.hasRejectedRows() ? " AND rejected_rows > 0" : " AND rejected_rows = 0");
        }
        val count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM schema_serpent.vendor_price_import" + where,
                parameters, Long.class);
        parameters.addValue("limit", request.size());
        parameters.addValue("offset", (long) request.page() * request.size());
        val imports = jdbcTemplate.query("SELECT " + SUMMARY_COLUMNS
                        + " FROM schema_serpent.vendor_price_import" + where
                        + " ORDER BY started_at DESC, id DESC LIMIT :limit OFFSET :offset",
                parameters, this::mapSummary);
        val totalRows = count == null ? 0 : count;
        val totalPages = totalRows == 0 ? 0 : (totalRows + request.size() - 1) / request.size();
        return new VendorPriceImportPage(imports,
                new VendorPriceImportPage.PageMetadata(request.page(), request.size(), totalRows, totalPages));
    }

    @Override
    public Optional<VendorPriceImportDetails> findById(UUID importId) {
        val parameters = new MapSqlParameterSource("importId", importId);
        return jdbcTemplate.query("SELECT " + SUMMARY_COLUMNS
                        + ", transformation_scenario FROM schema_serpent.vendor_price_import WHERE id = :importId",
                parameters,
                (resultSet, rowNumber) -> new VendorPriceImportDetails(
                        mapSummary(resultSet, rowNumber),
                        scenario(resultSet.getString("transformation_scenario"))))
                .stream().findFirst();
    }

    private MapSqlParameterSource resultParameters(UUID importId, ImportResult result) {
        return new MapSqlParameterSource()
                .addValue("importId", importId)
                .addValue("totalRows", result.totalRows())
                .addValue("insertedRows", result.insertedRows())
                .addValue("duplicateRows", result.duplicateRows())
                .addValue("rejectedRows", result.rejectedRows())
                .addValue("skippedRows", result.skippedRows());
    }

    private VendorPriceImportPage.ImportSummary mapSummary(ResultSet resultSet, int ignoredRowNumber)
            throws SQLException {
        return new VendorPriceImportPage.ImportSummary(
                resultSet.getObject("id", UUID.class),
                resultSet.getString("source_file_name"),
                resultSet.getString("source_file_hash"),
                resultSet.getString("source_format"),
                nullableLong(resultSet, "source_file_size"),
                VendorPriceImportStatus.valueOf(resultSet.getString("status")),
                resultSet.getObject("started_at", OffsetDateTime.class),
                resultSet.getObject("finished_at", OffsetDateTime.class),
                nullableLong(resultSet, "duration_ms"),
                resultSet.getLong("total_rows"),
                resultSet.getLong("inserted_rows"),
                resultSet.getLong("duplicate_rows"),
                resultSet.getLong("rejected_rows"),
                resultSet.getLong("skipped_rows"),
                resultSet.getString("error_type"),
                resultSet.getString("error_message"),
                resultSet.getString("destination_file_name"));
    }

    private Long nullableLong(ResultSet resultSet, String column) throws SQLException {
        val value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : value;
    }

    private Map<String, Object> scenario(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read stored transformation scenario", exception);
        }
    }

    private String toJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Cannot serialize transformation scenario", exception);
        }
    }

    private void requireUpdated(int rows, UUID importId) {
        if (rows != 1) {
            throw new IllegalStateException("Vendor price import does not exist or is not updateable: " + importId);
        }
    }
}
