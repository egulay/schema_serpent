/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.repository;

import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.report.ReportField;
import io.gulay.schemaserpent.data.report.ReportPage;
import io.gulay.schemaserpent.data.report.ReportQueryPlan;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.util.UUID;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.joining;

import static io.gulay.schemaserpent.data.report.ReportQueryPlan.*;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.*;

@Repository
@RequiredArgsConstructor
public class JdbcVendorPriceReportRepository implements VendorPriceReportRepository {
    private static final String TABLE = "schema_serpent.vendor_price";
    private static final String ALIAS = "vp";

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public int saveAll(List<VendorPriceModel> prices) {
        if (prices.isEmpty()) {
            return 0;
        }
        val sql = """
                INSERT INTO schema_serpent.vendor_price (
                    id, import_id, vendor_name, vendor_product_code, product_name, product_details, category,
                    list_price, sale_price, vat_rate, currency, converted_currency, list_price_try, sale_price_try,
                    exchange_rate_date, exchange_rate_value, source_row_number
                ) SELECT
                    :id, :importId, :vendorName, :vendorProductCode, :productName, :productDetails, :category,
                    :listPrice, :salePrice, :vatRate, :currency, :convertedCurrency, :listPriceTry, :salePriceTry,
                    :exchangeRateDate, :exchangeRateValue, :sourceRowNumber
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM schema_serpent.vendor_price existing_price
                    JOIN schema_serpent.vendor_price_import existing_import
                      ON existing_import.id = existing_price.import_id
                    JOIN schema_serpent.vendor_price_import current_import
                      ON current_import.id = :importId
                    WHERE existing_import.source_file_hash = current_import.source_file_hash
                      AND existing_price.source_row_number = :sourceRowNumber
                )
                ON CONFLICT (import_id, source_row_number) DO NOTHING
                """;
        lockSourceFile(prices.get(0).getImportId());
        val parameters = prices.stream().map(this::insertParameters).toArray(MapSqlParameterSource[]::new);
        return Arrays.stream(jdbcTemplate.batchUpdate(sql, parameters))
                .map(updateCount -> updateCount == Statement.SUCCESS_NO_INFO ? 1 : Math.max(updateCount, 0))
                .sum();
    }

    private MapSqlParameterSource insertParameters(VendorPriceModel price) {
        return new MapSqlParameterSource()
                .addValue("id", price.getId())
                .addValue("importId", price.getImportId())
                .addValue("vendorName", price.getVendorName())
                .addValue("vendorProductCode", price.getVendorProductCode())
                .addValue("productName", price.getProductName())
                .addValue("productDetails", price.getProductDetails())
                .addValue("category", price.getCategory())
                .addValue("listPrice", price.getListPrice())
                .addValue("salePrice", price.getSalePrice())
                .addValue("vatRate", price.getVatRate())
                .addValue("currency", price.getCurrency())
                .addValue("convertedCurrency", price.getConvertedCurrency())
                .addValue("listPriceTry", price.getListPriceTry())
                .addValue("salePriceTry", price.getSalePriceTry())
                .addValue("exchangeRateDate", price.getExchangeRateDate())
                .addValue("exchangeRateValue", price.getExchangeRateValue())
                .addValue("sourceRowNumber", price.getSourceRowNumber());
    }

    private void lockSourceFile(UUID importId) {
        val parameters = new MapSqlParameterSource("importId", importId);
        jdbcTemplate.query("""
                SELECT pg_advisory_xact_lock(hashtextextended(source_file_hash, 0))
                FROM schema_serpent.vendor_price_import
                WHERE id = :importId
                """, parameters, resultSet -> {
            resultSet.next();
            return null;
        });
    }

    @Override
    public Set<Integer> findImportedSourceRows(
            String sourceFileHash,
            int firstRowNumber,
            int lastRowNumber
    ) {
        val parameters = new MapSqlParameterSource()
                .addValue("sourceFileHash", sourceFileHash)
                .addValue("firstRowNumber", firstRowNumber)
                .addValue("lastRowNumber", lastRowNumber);
        return jdbcTemplate.queryForList("""
                SELECT vp.source_row_number
                FROM schema_serpent.vendor_price vp
                JOIN schema_serpent.vendor_price_import vpi ON vpi.id = vp.import_id
                WHERE vpi.source_file_hash = :sourceFileHash
                  AND vp.source_row_number BETWEEN :firstRowNumber AND :lastRowNumber
                """, parameters, Integer.class).stream().collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public ReportPage execute(ReportQueryPlan plan) {
        val parameters = new MapSqlParameterSource();
        val counter = new ParameterCounter();
        val unpagedSql = buildUnpagedSql(plan, parameters, counter);
        val totalRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM (" + unpagedSql + ") report_count", parameters, Long.class);

        val pagedSql = new StringBuilder(unpagedSql);
        appendOrderBy(pagedSql, plan);
        pagedSql.append(" LIMIT :reportLimit OFFSET :reportOffset");
        parameters.addValue("reportLimit", plan.pageSize());
        parameters.addValue("reportOffset", (long) plan.pageNumber() * plan.pageSize());

        val rows = jdbcTemplate.query(pagedSql.toString(), parameters, new ColumnMapRowMapper());
        val columns = Stream.concat(
                plan.select().stream().map(field -> new ReportPage.Column(field.apiName(), field.valueType())),
                plan.metrics().stream().map(metric -> new ReportPage.Column(metric.alias(), metricType(metric))))
                .toList();
        val count = totalRows == null ? 0 : totalRows;
        val totalPages = count == 0 ? 0 : (count + plan.pageSize() - 1) / plan.pageSize();
        return new ReportPage(columns, rows,
                new ReportPage.PageMetadata(plan.pageNumber(), plan.pageSize(), count, totalPages));
    }

    private String buildUnpagedSql(ReportQueryPlan plan, MapSqlParameterSource parameters,
                                   ParameterCounter counter) {
        val sql = new StringBuilder("SELECT ");
        val selections = Stream.concat(
                        plan.select().stream().map(field -> field.sql(ALIAS) + " AS \"" + field.apiName() + "\""),
                        plan.metrics().stream().map(metric -> metricSql(metric) + " AS \"" + metric.alias() + "\""))
                .collect(joining(", "));
        sql.append(selections);
        sql.append(" FROM ").append(fromSql(plan.rowMode()));
        if (plan.where() != null) {
            sql.append(" WHERE ").append(filterSql(plan.where(), plan, parameters, counter, false));
        }
        if (!plan.groupBy().isEmpty()) {
            sql.append(" GROUP BY ").append(plan.groupBy().stream()
                    .map(field -> field.sql(ALIAS)).collect(joining(", ")));
        }
        if (plan.having() != null) {
            sql.append(" HAVING ").append(filterSql(plan.having(), plan, parameters, counter, true));
        }
        return sql.toString();
    }

    private String fromSql(RowMode rowMode) {
        if (rowMode == RowMode.ALL) {
            return TABLE + " " + ALIAS + " JOIN schema_serpent.vendor_price_import vpi ON vpi.id = "
                    + ALIAS + ".import_id";
        }
        return "(SELECT ranked.* FROM (SELECT source.*, ROW_NUMBER() OVER ("
                + "PARTITION BY vendor_name, vendor_product_code "
                + "ORDER BY imported_at DESC, id DESC) AS report_row_number FROM "
                + TABLE + " source) ranked WHERE ranked.report_row_number = 1) " + ALIAS
                + " JOIN schema_serpent.vendor_price_import vpi ON vpi.id = " + ALIAS + ".import_id";
    }

    private String filterSql(PlannedFilter filter, ReportQueryPlan plan, MapSqlParameterSource parameters,
                             ParameterCounter counter, boolean having) {
        if (filter.logic() != null) {
            return filter.conditions().stream()
                    .map(child -> "(" + filterSql(child, plan, parameters, counter, having) + ")")
                    .collect(joining(" " + filter.logic().name() + " "));
        }
        val expression = having
                ? metricSql(plan.metricsByAlias().get(filter.metricAlias()))
                : filter.field().sql(ALIAS);
        return predicateSql(expression, filter, parameters, counter);
    }

    private String predicateSql(String expression, PlannedFilter filter,
                                MapSqlParameterSource parameters, ParameterCounter counter) {
        return switch (filter.operator()) {
            case IS_NULL -> expression + " IS NULL";
            case IS_NOT_NULL -> expression + " IS NOT NULL";
            case IN, NOT_IN -> {
                val parameter = counter.next();
                parameters.addValue(parameter, filter.values().stream()
                        .map(value -> convert(filter.valueType(), filter.field().apiName(), value)).toList());
                yield expression + (filter.operator() == FilterOperator.IN ? " IN " : " NOT IN ")
                        + "(:" + parameter + ")";
            }
            case BETWEEN -> {
                val lower = counter.next();
                val upper = counter.next();
                parameters.addValue(lower,
                        convert(filter.valueType(), filter.field().apiName(), filter.values().get(0)));
                parameters.addValue(upper,
                        convert(filter.valueType(), filter.field().apiName(), filter.values().get(1)));
                yield expression + " BETWEEN :" + lower + " AND :" + upper;
            }
            case JSON_CONTAINS -> {
                val parameter = counter.next();
                parameters.addValue(parameter, toJson(filter.value()));
                yield expression + " @> CAST(:" + parameter + " AS jsonb)";
            }
            default -> {
                val parameter = counter.next();
                val value = convert(filter.valueType(), filter.field().apiName(), filter.value());
                parameters.addValue(parameter, value);
                yield expression + " " + sqlOperator(filter.operator()) + " :" + parameter
                        + patternEscapeClause(filter.operator());
            }
        };
    }

    static String patternEscapeClause(FilterOperator operator) {
        return operator == FilterOperator.LIKE || operator == FilterOperator.ILIKE
                ? " ESCAPE E'\\\\'"
                : "";
    }

    private void appendOrderBy(StringBuilder sql, ReportQueryPlan plan) {
        if (plan.sort().isEmpty()) {
            sql.append(" ORDER BY 1");
            return;
        }
        sql.append(" ORDER BY ");
        sql.append(plan.sort().stream().map(sort -> {
            val expression = sort.metricAlias() == null
                    ? "\"" + sort.field().apiName() + "\""
                    : "\"" + sort.metricAlias() + "\"";
            return expression + " " + sort.direction().name();
        }).collect(joining(", ")));
    }

    private String metricSql(PlannedMetric metric) {
        val field = metric.field().sql(ALIAS);
        return switch (metric.function()) {
            case COUNT -> "COUNT(" + field + ")";
            case COUNT_DISTINCT -> "COUNT(DISTINCT " + field + ")";
            case SUM -> "SUM(" + field + ")";
            case AVG -> "AVG(" + field + ")";
            case MIN -> "MIN(" + field + ")";
            case MAX -> "MAX(" + field + ")";
        };
    }

    private ReportField.ValueType metricType(PlannedMetric metric) {
        return switch (metric.function()) {
            case COUNT, COUNT_DISTINCT -> ReportField.ValueType.INTEGER;
            case SUM, AVG -> ReportField.ValueType.DECIMAL;
            case MIN, MAX -> metric.field().valueType();
        };
    }

    private Object convert(ReportField.ValueType valueType, String fieldName, Object value) {
        if (value == null) {
            return null;
        }
        try {
            return switch (valueType) {
                case TEXT -> value.toString();
                case UUID -> UUID.fromString(value.toString());
                case INTEGER -> value instanceof Number number ? number.intValue() : Integer.parseInt(value.toString());
                case DECIMAL -> value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
                case DATE -> LocalDate.parse(value.toString());
                case TIMESTAMP -> OffsetDateTime.parse(value.toString());
                case JSON -> toJson(value);
            };
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid value for " + fieldName + ": " + value, exception);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid JSON filter value", exception);
        }
    }

    private String sqlOperator(FilterOperator operator) {
        return switch (operator) {
            case EQ -> "=";
            case NE -> "<>";
            case GT -> ">";
            case GTE -> ">=";
            case LT -> "<";
            case LTE -> "<=";
            case LIKE -> "LIKE";
            case ILIKE -> "ILIKE";
            default -> throw new IllegalArgumentException("Operator is handled separately: " + operator);
        };
    }

    private static final class ParameterCounter {
        private int value;

        private String next() {
            return "p" + value++;
        }
    }
}
