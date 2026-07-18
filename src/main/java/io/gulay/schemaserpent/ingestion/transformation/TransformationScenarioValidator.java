/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import lombok.val;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.*;

@Component
public class TransformationScenarioValidator {
    private static final int MAX_MAPPINGS = 20;
    private static final int MAX_STEPS_PER_MAPPING = 20;
    private static final int MAX_ROW_FILTERS = 20;
    private static final int MAX_CONDITIONS_PER_FILTER = 20;
    private static final int MAX_PATTERN_LENGTH = 500;
    private static final EnumSet<TargetField> REQUIRED_TARGETS = EnumSet.of(
            TargetField.VENDOR_NAME,
            TargetField.VENDOR_PRODUCT_CODE,
            TargetField.PRODUCT_NAME,
            TargetField.LIST_PRICE,
            TargetField.SALE_PRICE,
            TargetField.VAT_RATE,
            TargetField.CURRENCY
    );

    public void validate(TransformationScenario scenario, List<String> headers) {
        if (scenario == null) {
            throw new IllegalArgumentException("Transformation scenario is required");
        }
        if (headers == null || headers.isEmpty()) {
            throw new IllegalArgumentException("Source headers are required");
        }
        validateConfidence(scenario.confidence());
        if (scenario.mappings().isEmpty() || scenario.mappings().size() > MAX_MAPPINGS) {
            throw new IllegalArgumentException("Scenario must contain 1 to " + MAX_MAPPINGS + " mappings");
        }

        val mappedTargets = new HashSet<TargetField>();
        scenario.mappings().forEach(mapping -> validateMapping(mapping, headers, mappedTargets));
        val missingTargets = EnumSet.copyOf(REQUIRED_TARGETS);
        missingTargets.removeAll(mappedTargets);
        if (!missingTargets.isEmpty()) {
            throw new IllegalArgumentException("Scenario is missing required target mappings: " + missingTargets);
        }

        if (scenario.rowFilters().size() > MAX_ROW_FILTERS) {
            throw new IllegalArgumentException("Scenario contains too many row filters");
        }
        scenario.rowFilters().forEach(filter -> validateFilter(filter, headers));
    }

    private void validateConfidence(BigDecimal confidence) {
        if (confidence == null || confidence.compareTo(BigDecimal.ZERO) < 0
                || confidence.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Scenario confidence must be between 0 and 1");
        }
    }

    private void validateMapping(FieldMapping mapping, List<String> headers, HashSet<TargetField> mappedTargets) {
        if (mapping == null || mapping.target() == null || mapping.sourceStrategy() == null) {
            throw new IllegalArgumentException("Each mapping requires target and sourceStrategy");
        }
        if (!mappedTargets.add(mapping.target())) {
            throw new IllegalArgumentException("Duplicate target mapping: " + mapping.target());
        }
        if (mapping.steps().size() > MAX_STEPS_PER_MAPPING) {
            throw new IllegalArgumentException("Too many transformation steps for " + mapping.target());
        }

        if (mapping.sourceStrategy() == SourceStrategy.LITERAL) {
            if (mapping.literal() == null || !mapping.sources().isEmpty()) {
                throw new IllegalArgumentException("LITERAL mapping requires literal and no sources: "
                        + mapping.target());
            }
        } else {
            if (mapping.sources().isEmpty() || mapping.literal() != null) {
                throw new IllegalArgumentException(mapping.sourceStrategy()
                        + " mapping requires sources and no literal: " + mapping.target());
            }
            if (mapping.sourceStrategy() == SourceStrategy.SINGLE && mapping.sources().size() != 1) {
                throw new IllegalArgumentException("SINGLE mapping requires exactly one source: "
                        + mapping.target());
            }
            mapping.sources().forEach(source -> validateSource(source, headers));
        }
        mapping.steps().forEach(step -> validateStep(step, mapping.target()));
    }

    private void validateStep(TransformationStep step, TargetField target) {
        if (step == null || step.operation() == null) {
            throw new IllegalArgumentException("Transformation operation is required for " + target);
        }
        switch (step.operation()) {
            case REGEX_EXTRACT, REGEX_REPLACE -> validatePattern(step.parameters().get("pattern"), target.name());
            case LOOKUP -> {
                if (step.lookup().isEmpty()) {
                    throw new IllegalArgumentException("LOOKUP requires lookup values for " + target);
                }
            }
            case NULL_IF_IN -> {
                if (step.values().isEmpty()) {
                    throw new IllegalArgumentException("NULL_IF_IN requires values for " + target);
                }
            }
            case MULTIPLY -> requireParameter(step, "factor", target);
            case ROUND -> requireParameter(step, "scale", target);
            default -> {
            }
        }
    }

    private void requireParameter(TransformationStep step, String parameter, TargetField target) {
        if (step.parameters().get(parameter) == null || step.parameters().get(parameter).isBlank()) {
            throw new IllegalArgumentException(step.operation() + " requires " + parameter + " for " + target);
        }
    }

    private void validateFilter(RowFilter filter, List<String> headers) {
        if (filter == null || filter.logic() == null || filter.conditions().isEmpty()
                || filter.conditions().size() > MAX_CONDITIONS_PER_FILTER) {
            throw new IllegalArgumentException("Each row filter requires logic and 1 to "
                    + MAX_CONDITIONS_PER_FILTER + " conditions");
        }
        filter.conditions().forEach(condition -> {
            if (condition == null || condition.operator() == null) {
                throw new IllegalArgumentException("Each row filter condition requires an operator");
            }
            validateSource(condition.source(), headers);
            switch (condition.operator()) {
                case MATCHES -> validatePattern(condition.value(), "row filter");
                case IN, NOT_IN -> {
                    if (condition.values().isEmpty()) {
                        throw new IllegalArgumentException(condition.operator() + " requires values");
                    }
                }
                case IS_EMPTY, IS_NOT_EMPTY -> {
                    if (condition.value() != null || !condition.values().isEmpty()) {
                        throw new IllegalArgumentException(condition.operator() + " accepts no values");
                    }
                }
                default -> {
                    if (condition.value() == null) {
                        throw new IllegalArgumentException(condition.operator() + " requires value");
                    }
                }
            }
        });
    }

    private void validateSource(SourceColumn source, List<String> headers) {
        if (source == null || source.index() < 0 || source.index() >= headers.size()) {
            throw new IllegalArgumentException("Source column index is outside the header range");
        }
        if (source.name() != null && !source.name().isBlank()
                && !source.name().equals(headers.get(source.index()))) {
            throw new IllegalArgumentException("Source column name does not match index " + source.index()
                    + ": expected " + headers.get(source.index()) + " but got " + source.name());
        }
    }

    private void validatePattern(String pattern, String context) {
        if (pattern == null || pattern.isBlank() || pattern.length() > MAX_PATTERN_LENGTH) {
            throw new IllegalArgumentException("Invalid regular expression for " + context);
        }
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException exception) {
            throw new IllegalArgumentException("Invalid regular expression for " + context, exception);
        }
    }
}
