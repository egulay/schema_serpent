package io.gulay.schemaserpent.data.repository;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.gulay.schemaserpent.data.report.ReportQueryRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;

class JdbcVendorPriceReportRepositoryTest {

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
