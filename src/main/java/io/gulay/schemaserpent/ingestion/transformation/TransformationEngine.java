package io.gulay.schemaserpent.ingestion.transformation;

import lombok.RequiredArgsConstructor;
import lombok.val;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static io.gulay.schemaserpent.ingestion.VendorPriceFilePreview.SourceRow;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status;
import static io.gulay.schemaserpent.ingestion.transformation.TransformationScenario.*;

@Component
@RequiredArgsConstructor
public class TransformationEngine {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern CURRENCY_CODE = Pattern.compile("^[A-Z]{3}$");
    private static final Map<String, String> CURRENCIES = Map.ofEntries(
            Map.entry("TL", "TRY"),
            Map.entry("₺", "TRY"),
            Map.entry("TRY", "TRY"),
            Map.entry("TÜRK LİRASI", "TRY"),
            Map.entry("TURK LIRASI", "TRY"),
            Map.entry("$", "USD"),
            Map.entry("US$", "USD"),
            Map.entry("USD", "USD"),
            Map.entry("US DOLLAR", "USD"),
            Map.entry("DOLLAR", "USD"),
            Map.entry("€", "EUR"),
            Map.entry("EURO", "EUR"),
            Map.entry("EUR", "EUR"),
            Map.entry("£", "GBP"),
            Map.entry("GBP", "GBP")
    );

    private final TransformationScenarioValidator scenarioValidator;

    public List<TransformationRowResult> transformPreview(
            TransformationScenario scenario,
            List<String> headers,
            List<SourceRow> rows
    ) {
        scenarioValidator.validate(scenario, headers);
        return rows.stream().map(row -> transform(scenario, row)).toList();
    }

    public TransformationRowResult transform(TransformationScenario scenario, SourceRow row) {
        if (shouldSkip(scenario.rowFilters(), row)) {
            return new TransformationRowResult(row.rowNumber(), Status.SKIPPED, null, List.of(), List.of());
        }

        val values = new EnumMap<TargetField, Object>(TargetField.class);
        val errors = new ArrayList<String>();
        scenario.mappings().forEach(mapping -> {
            try {
                values.put(mapping.target(), transformMapping(mapping, row));
            } catch (RuntimeException exception) {
                errors.add(mapping.target() + ": " + exception.getMessage());
            }
        });

        if (!errors.isEmpty()) {
            return new TransformationRowResult(row.rowNumber(), Status.REJECTED, null, errors, List.of());
        }

        val draft = draft(values);
        validateDraft(draft, errors);
        val warnings = warnings(draft);
        return new TransformationRowResult(
                row.rowNumber(),
                errors.isEmpty() ? Status.ACCEPTED : Status.REJECTED,
                errors.isEmpty() ? draft : null,
                errors,
                warnings);
    }

    private Object transformMapping(FieldMapping mapping, SourceRow row) {
        var value = sourceValue(mapping, row);
        for (val step : mapping.steps()) {
            value = apply(step, value);
        }
        return convertTarget(mapping.target(), value);
    }

    private Object sourceValue(FieldMapping mapping, SourceRow row) {
        if (mapping.sourceStrategy() == SourceStrategy.LITERAL) {
            return mapping.literal();
        }
        val sourceValues = mapping.sources().stream()
                .map(source -> value(row, source))
                .toList();
        return switch (mapping.sourceStrategy()) {
            case SINGLE -> sourceValues.get(0);
            case FIRST_NON_BLANK -> sourceValues.stream()
                    .filter(value -> value != null && !value.isBlank())
                    .findFirst()
                    .orElse(null);
            case CONCAT -> sourceValues.stream()
                    .filter(value -> value != null && !value.isBlank())
                    .collect(Collectors.joining(mapping.separator() == null ? " " : mapping.separator()));
            case LITERAL -> mapping.literal();
        };
    }

    private Object apply(TransformationStep step, Object value) {
        return switch (step.operation()) {
            case TRIM -> value == null ? null : text(value).strip();
            case NORMALIZE_WHITESPACE -> value == null ? null
                    : WHITESPACE.matcher(text(value).strip()).replaceAll(" ");
            case UPPERCASE -> value == null ? null : text(value).toUpperCase(Locale.ROOT);
            case LOWERCASE -> value == null ? null : text(value).toLowerCase(Locale.ROOT);
            case TITLE_CASE -> value == null ? null : titleCase(text(value));
            case NULL_IF_EMPTY -> value == null || text(value).isBlank() ? null : value;
            case NULL_IF_IN -> nullIfIn(step, value);
            case LOOKUP -> lookup(step, value);
            case REGEX_EXTRACT -> regexExtract(step, value);
            case REGEX_REPLACE -> regexReplace(step, value);
            case PARSE_DECIMAL -> parseDecimal(step, value);
            case PARSE_PERCENT -> parsePercent(step, value);
            case NORMALIZE_CURRENCY -> normalizeCurrency(step, value);
            case MULTIPLY -> value == null ? null
                    : decimal(value).multiply(new BigDecimal(step.parameters().get("factor")));
            case ROUND -> value == null ? null : decimal(value).setScale(
                    Integer.parseInt(step.parameters().get("scale")),
                    roundingMode(step.parameters().get("roundingMode")));
        };
    }

    private Object nullIfIn(TransformationStep step, Object value) {
        if (value == null) {
            return null;
        }
        val candidate = text(value);
        val caseInsensitive = booleanParameter(step, "caseInsensitive", true);
        val matches = step.values().stream().anyMatch(item -> caseInsensitive
                ? item.equalsIgnoreCase(candidate)
                : item.equals(candidate));
        return matches ? null : value;
    }

    private Object lookup(TransformationStep step, Object value) {
        if (value == null) {
            return null;
        }
        val candidate = text(value);
        val direct = step.lookup().get(candidate);
        if (direct != null) {
            return direct;
        }
        if (booleanParameter(step, "caseInsensitive", false)) {
            val match = step.lookup().entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(candidate))
                    .map(Map.Entry::getValue)
                    .findFirst();
            if (match.isPresent()) {
                return match.get();
            }
        }
        return booleanParameter(step, "keepOriginalWhenMissing", true) ? value : null;
    }

    private Object regexExtract(TransformationStep step, Object value) {
        if (value == null) {
            return null;
        }
        val matcher = Pattern.compile(step.parameters().get("pattern")).matcher(text(value));
        if (!matcher.find()) {
            return booleanParameter(step, "keepOriginalWhenMissing", false) ? value : null;
        }
        val group = Integer.parseInt(step.parameters().getOrDefault("group", "0"));
        if (group < 0 || group > matcher.groupCount()) {
            throw new IllegalArgumentException("regex group does not exist: " + group);
        }
        return matcher.group(group);
    }

    private Object regexReplace(TransformationStep step, Object value) {
        return value == null ? null : Pattern.compile(step.parameters().get("pattern"))
                .matcher(text(value))
                .replaceAll(step.parameters().getOrDefault("replacement", ""));
    }

    private Object parseDecimal(TransformationStep step, Object value) {
        if (value == null || text(value).isBlank()) {
            return null;
        }
        var candidate = text(value).strip();
        val negativeParentheses = candidate.startsWith("(") && candidate.endsWith(")");
        if (negativeParentheses) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        if (booleanParameter(step, "removeNonNumeric", true)) {
            candidate = candidate.replaceAll("[^0-9+\\-.,]", "");
        }
        val groupingSeparator = step.parameters().get("groupingSeparator");
        if (groupingSeparator != null && !groupingSeparator.isEmpty()) {
            candidate = candidate.replace(groupingSeparator, "");
        }
        val decimalSeparator = step.parameters().getOrDefault("decimalSeparator", ".");
        if ((groupingSeparator == null || groupingSeparator.isEmpty())
                && candidate.contains(".") && candidate.contains(",")) {
            val inferredGroupingSeparator = ".".equals(decimalSeparator) ? "," : ".";
            candidate = candidate.replace(inferredGroupingSeparator, "");
        } else if ((groupingSeparator == null || groupingSeparator.isEmpty())
                && ".".equals(decimalSeparator) && candidate.contains(",")) {
            candidate = candidate.replace(",", "");
        }
        if (!".".equals(decimalSeparator)) {
            candidate = candidate.replace(decimalSeparator, ".");
        }
        val parsed = new BigDecimal(candidate);
        return negativeParentheses ? parsed.negate() : parsed;
    }

    private Object parsePercent(TransformationStep step, Object value) {
        val parsed = parseDecimal(step, value);
        if (parsed == null) {
            return null;
        }
        return "FRACTION".equalsIgnoreCase(step.parameters().getOrDefault("inputMode", "PERCENT"))
                ? decimal(parsed).multiply(BigDecimal.valueOf(100))
                : parsed;
    }

    private Object normalizeCurrency(TransformationStep step, Object value) {
        if (value == null) {
            return null;
        }
        val candidate = text(value).strip().toUpperCase(Locale.ROOT);
        val scenarioValue = step.lookup().entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(candidate))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
        return scenarioValue == null ? CURRENCIES.getOrDefault(candidate, candidate)
                : scenarioValue.toUpperCase(Locale.ROOT);
    }

    private Object convertTarget(TargetField target, Object value) {
        if (value == null) {
            return null;
        }
        return switch (target) {
            case LIST_PRICE, SALE_PRICE, VAT_RATE -> decimal(value);
            case CURRENCY -> normalizeCurrency(
                    new TransformationStep(Operation.NORMALIZE_CURRENCY, Map.of(), Map.of(), List.of()), value);
            default -> text(value).strip();
        };
    }

    private VendorPriceDraft draft(EnumMap<TargetField, Object> values) {
        return new VendorPriceDraft(
                string(values.get(TargetField.VENDOR_NAME)),
                string(values.get(TargetField.VENDOR_PRODUCT_CODE)),
                string(values.get(TargetField.PRODUCT_NAME)),
                string(values.get(TargetField.PRODUCT_DETAILS)),
                string(values.get(TargetField.CATEGORY)),
                number(values.get(TargetField.LIST_PRICE)),
                number(values.get(TargetField.SALE_PRICE)),
                number(values.get(TargetField.VAT_RATE)),
                string(values.get(TargetField.CURRENCY))
        );
    }

    private void validateDraft(VendorPriceDraft draft, List<String> errors) {
        requiredText(draft.vendorName(), 255, "vendorName", errors);
        requiredText(draft.vendorProductCode(), 255, "vendorProductCode", errors);
        requiredText(draft.productName(), 500, "productName", errors);
        optionalText(draft.productDetails(), 2000, "productDetails", errors);
        optionalText(draft.category(), 255, "category", errors);
        nonNegative(draft.listPrice(), "listPrice", errors);
        nonNegative(draft.salePrice(), "salePrice", errors);
        if (draft.vatRate() == null || draft.vatRate().compareTo(BigDecimal.ZERO) < 0
                || draft.vatRate().compareTo(BigDecimal.valueOf(100)) > 0) {
            errors.add("vatRate must be between 0 and 100");
        }
        if (draft.currency() == null || !CURRENCY_CODE.matcher(draft.currency()).matches()) {
            errors.add("currency must be a three-letter uppercase code");
        }
    }

    private List<String> warnings(VendorPriceDraft draft) {
        if (draft.listPrice() != null && draft.salePrice() != null
                && draft.salePrice().compareTo(draft.listPrice()) > 0) {
            return List.of("salePrice is greater than listPrice");
        }
        return List.of();
    }

    private boolean shouldSkip(List<RowFilter> filters, SourceRow row) {
        return filters.stream().anyMatch(filter -> {
            val results = filter.conditions().stream().map(condition -> matches(condition, row)).toList();
            return filter.logic() == LogicalOperator.AND
                    ? results.stream().allMatch(Boolean::booleanValue)
                    : results.stream().anyMatch(Boolean::booleanValue);
        });
    }

    private boolean matches(RowCondition condition, SourceRow row) {
        val candidate = value(row, condition.source());
        return switch (condition.operator()) {
            case IS_EMPTY -> candidate == null || candidate.isBlank();
            case IS_NOT_EMPTY -> candidate != null && !candidate.isBlank();
            case EQ -> candidate != null && candidate.equals(condition.value());
            case NE -> candidate == null || !candidate.equals(condition.value());
            case CONTAINS -> candidate != null && candidate.contains(condition.value());
            case STARTS_WITH -> candidate != null && candidate.startsWith(condition.value());
            case ENDS_WITH -> candidate != null && candidate.endsWith(condition.value());
            case MATCHES -> candidate != null && Pattern.compile(condition.value()).matcher(candidate).matches();
            case IN -> candidate != null && condition.values().contains(candidate);
            case NOT_IN -> candidate == null || !condition.values().contains(candidate);
        };
    }

    private String value(SourceRow row, SourceColumn source) {
        return source.index() < row.values().size() ? row.values().get(source.index()) : "";
    }

    private String titleCase(String value) {
        return WHITESPACE.splitAsStream(value.strip())
                .map(word -> word.isEmpty() ? word
                        : word.substring(0, 1).toUpperCase(Locale.ROOT)
                        + word.substring(1).toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" "));
    }

    private boolean booleanParameter(TransformationStep step, String name, boolean defaultValue) {
        return Boolean.parseBoolean(step.parameters().getOrDefault(name, Boolean.toString(defaultValue)));
    }

    private RoundingMode roundingMode(String value) {
        return value == null ? RoundingMode.HALF_UP : RoundingMode.valueOf(value.toUpperCase(Locale.ROOT));
    }

    private BigDecimal decimal(Object value) {
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(text(value));
    }

    private String text(Object value) {
        return value.toString();
    }

    private String string(Object value) {
        return value == null ? null : value.toString();
    }

    private BigDecimal number(Object value) {
        return value == null ? null : decimal(value);
    }

    private void requiredText(String value, int maximum, String field, List<String> errors) {
        if (value == null || value.isBlank()) {
            errors.add(field + " is required");
        } else {
            optionalText(value, maximum, field, errors);
        }
    }

    private void optionalText(String value, int maximum, String field, List<String> errors) {
        if (value != null && value.length() > maximum) {
            errors.add(field + " exceeds maximum length " + maximum);
        }
    }

    private void nonNegative(BigDecimal value, String field, List<String> errors) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            errors.add(field + " must be present and non-negative");
        }
    }
}
