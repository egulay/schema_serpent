/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator;

public enum ReportField {
    ID("id", "id", ValueType.UUID, false, aggregations(Aggregation.COUNT, Aggregation.COUNT_DISTINCT)),
    IMPORT_ID("importId", "id", ValueType.UUID, true,
            aggregations(Aggregation.COUNT, Aggregation.COUNT_DISTINCT)),
    VENDOR_NAME("vendorName", "vendor_name", ValueType.TEXT, false, textAggregations()),
    VENDOR_PRODUCT_CODE("vendorProductCode", "vendor_product_code", ValueType.TEXT, false, textAggregations()),
    PRODUCT_NAME("productName", "product_name", ValueType.TEXT, false, textAggregations()),
    PRODUCT_DETAILS("productDetails", "product_details", ValueType.TEXT, false, textAggregations()),
    CATEGORY("category", "category", ValueType.TEXT, false, textAggregations()),
    LIST_PRICE("listPrice", "list_price", ValueType.DECIMAL, false, numericAggregations()),
    SALE_PRICE("salePrice", "sale_price", ValueType.DECIMAL, false, numericAggregations()),
    LIST_PRICE_TRY("listPriceTry", "list_price_try", ValueType.DECIMAL, false, numericAggregations()),
    SALE_PRICE_TRY("salePriceTry", "sale_price_try", ValueType.DECIMAL, false, numericAggregations()),
    VAT_RATE("vatRate", "vat_rate", ValueType.DECIMAL, false, numericAggregations()),
    CURRENCY("currency", "currency", ValueType.TEXT, false, textAggregations()),
    CONVERTED_CURRENCY("convertedCurrency", "converted_currency", ValueType.TEXT, false, textAggregations()),
    EXCHANGE_RATE_DATE("exchangeRateDate", "exchange_rate_date", ValueType.DATE, false,
            aggregations(Aggregation.COUNT, Aggregation.MIN, Aggregation.MAX)),
    EXCHANGE_RATE_VALUE("exchangeRateValue", "exchange_rate_value", ValueType.DECIMAL, false,
            numericAggregations()),
    SOURCE_FILE_NAME("sourceFileName", "source_file_name", ValueType.TEXT, true, textAggregations()),
    SOURCE_FILE_HASH("sourceFileHash", "source_file_hash", ValueType.TEXT, true, textAggregations()),
    SOURCE_ROW_NUMBER("sourceRowNumber", "source_row_number", ValueType.INTEGER, false, numericAggregations()),
    TRANSFORMATION_SCENARIO("transformationScenario", "transformation_scenario", ValueType.JSON, true,
            aggregations(Aggregation.COUNT)),
    IMPORTED_AT("importedAt", "imported_at", ValueType.TIMESTAMP, false,
            aggregations(Aggregation.COUNT, Aggregation.MIN, Aggregation.MAX));

    private final String apiName;
    private final String columnName;
    private final ValueType valueType;
    private final boolean importField;
    private final Set<Aggregation> aggregations;

    ReportField(String apiName, String columnName, ValueType valueType, boolean importField,
                Set<Aggregation> aggregations) {
        this.apiName = apiName;
        this.columnName = columnName;
        this.valueType = valueType;
        this.importField = importField;
        this.aggregations = aggregations;
    }

    public String apiName() {
        return apiName;
    }

    public String sql(String tableAlias) {
        return (importField ? "vpi" : tableAlias) + "." + columnName;
    }

    public ValueType valueType() {
        return valueType;
    }

    public boolean supports(Aggregation aggregation) {
        return aggregations.contains(aggregation);
    }

    public static boolean supports(ValueType valueType, FilterOperator operator) {
        return switch (valueType) {
            case JSON -> operator == FilterOperator.IS_NULL || operator == FilterOperator.IS_NOT_NULL
                    || operator == FilterOperator.JSON_CONTAINS;
            case UUID -> operator != FilterOperator.LIKE && operator != FilterOperator.ILIKE
                    && operator != FilterOperator.BETWEEN;
            case TEXT -> operator != FilterOperator.GT && operator != FilterOperator.GTE
                    && operator != FilterOperator.LT && operator != FilterOperator.LTE
                    && operator != FilterOperator.BETWEEN && operator != FilterOperator.JSON_CONTAINS;
            case DECIMAL, INTEGER, DATE, TIMESTAMP -> operator != FilterOperator.LIKE
                    && operator != FilterOperator.ILIKE && operator != FilterOperator.JSON_CONTAINS;
        };
    }

    public static ReportField fromApiName(String apiName) {
        return Arrays.stream(values())
                .filter(field -> field.apiName.equals(apiName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown report field: " + apiName));
    }

    private static Set<Aggregation> numericAggregations() {
        return aggregations(Aggregation.COUNT, Aggregation.COUNT_DISTINCT, Aggregation.SUM,
                Aggregation.AVG, Aggregation.MIN, Aggregation.MAX);
    }

    private static Set<Aggregation> textAggregations() {
        return aggregations(Aggregation.COUNT, Aggregation.COUNT_DISTINCT, Aggregation.MIN, Aggregation.MAX);
    }

    private static Set<Aggregation> aggregations(Aggregation first, Aggregation... rest) {
        return EnumSet.of(first, rest);
    }

    public enum ValueType {
        TEXT,
        UUID,
        INTEGER,
        DECIMAL,
        DATE,
        TIMESTAMP,
        JSON
    }
}
