package io.gulay.schemaserpent.data.report;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import static io.gulay.schemaserpent.data.report.ReportQueryRequest.Aggregation;
import static io.gulay.schemaserpent.data.report.ReportQueryRequest.FilterOperator;

public enum ReportField {
    ID("id", "id", ValueType.UUID, aggregations(Aggregation.COUNT, Aggregation.COUNT_DISTINCT)),
    VENDOR_NAME("vendorName", "vendor_name", ValueType.TEXT, textAggregations()),
    VENDOR_PRODUCT_CODE("vendorProductCode", "vendor_product_code", ValueType.TEXT, textAggregations()),
    PRODUCT_NAME("productName", "product_name", ValueType.TEXT, textAggregations()),
    PRODUCT_DETAILS("productDetails", "product_details", ValueType.TEXT, textAggregations()),
    CATEGORY("category", "category", ValueType.TEXT, textAggregations()),
    LIST_PRICE("listPrice", "list_price", ValueType.DECIMAL, numericAggregations()),
    SALE_PRICE("salePrice", "sale_price", ValueType.DECIMAL, numericAggregations()),
    VAT_RATE("vatRate", "vat_rate", ValueType.DECIMAL, numericAggregations()),
    CURRENCY("currency", "currency", ValueType.TEXT, textAggregations()),
    SOURCE_FILE_NAME("sourceFileName", "source_file_name", ValueType.TEXT, textAggregations()),
    SOURCE_FILE_HASH("sourceFileHash", "source_file_hash", ValueType.TEXT, textAggregations()),
    SOURCE_ROW_NUMBER("sourceRowNumber", "source_row_number", ValueType.INTEGER, numericAggregations()),
    TRANSFORMATION_SCENARIO("transformationScenario", "transformation_scenario", ValueType.JSON,
            aggregations(Aggregation.COUNT)),
    IMPORTED_AT("importedAt", "imported_at", ValueType.TIMESTAMP,
            aggregations(Aggregation.COUNT, Aggregation.MIN, Aggregation.MAX));

    private final String apiName;
    private final String columnName;
    private final ValueType valueType;
    private final Set<Aggregation> aggregations;

    ReportField(String apiName, String columnName, ValueType valueType, Set<Aggregation> aggregations) {
        this.apiName = apiName;
        this.columnName = columnName;
        this.valueType = valueType;
        this.aggregations = aggregations;
    }

    public String apiName() {
        return apiName;
    }

    public String sql(String tableAlias) {
        return tableAlias + "." + columnName;
    }

    public ValueType valueType() {
        return valueType;
    }

    public boolean supports(Aggregation aggregation) {
        return aggregations.contains(aggregation);
    }

    public boolean supports(FilterOperator operator) {
        return supports(valueType, operator);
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
            case DECIMAL, INTEGER, TIMESTAMP -> operator != FilterOperator.LIKE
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
        TIMESTAMP,
        JSON
    }
}
