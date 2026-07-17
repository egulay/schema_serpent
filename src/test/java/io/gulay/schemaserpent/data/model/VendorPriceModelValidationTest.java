package io.gulay.schemaserpent.data.model;

import jakarta.validation.Validation;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VendorPriceModelValidationTest {

    @Test
    void acceptsValidVendorPrice() {
        assertTrue(violations(validModel()).isEmpty());
    }

    @Test
    void validatesRequiredFieldsFormatsAndNumericRanges() {
        val model = VendorPriceModel.builder()
                .id(UUID.randomUUID())
                .vendorName(" ")
                .vendorProductCode("")
                .productName(" ")
                .listPrice(new BigDecimal("-0.01"))
                .salePrice(new BigDecimal("-1"))
                .vatRate(new BigDecimal("101"))
                .currency("try")
                .sourceFileName("")
                .sourceFileHash("invalid")
                .sourceRowNumber(0)
                .transformationScenario(Map.of())
                .build();

        val properties = violations(model).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());

        assertTrue(properties.containsAll(java.util.Set.of(
                "vendorName", "vendorProductCode", "productName", "listPrice", "salePrice",
                "vatRate", "currency", "sourceFileName", "sourceFileHash", "sourceRowNumber",
                "transformationScenario")));
    }

    @Test
    void acceptsVatAndPriceBoundaries() {
        val zeroVat = validModel();
        zeroVat.setVatRate(BigDecimal.ZERO);
        zeroVat.setListPrice(BigDecimal.ZERO);
        zeroVat.setSalePrice(BigDecimal.ZERO);
        val fullVat = validModel();
        fullVat.setVatRate(new BigDecimal("100.00"));

        assertEquals(0, violations(zeroVat).size());
        assertEquals(0, violations(fullVat).size());
    }

    private VendorPriceModel validModel() {
        return VendorPriceModel.builder()
                .id(UUID.randomUUID())
                .vendorName("Solgar")
                .vendorProductCode("SOL-001")
                .productName("Vitamin C")
                .productDetails("1000 mg")
                .category("Vitamins")
                .listPrice(new BigDecimal("100.00"))
                .salePrice(new BigDecimal("90.00"))
                .vatRate(new BigDecimal("20.00"))
                .currency("TRY")
                .sourceFileName("prices.csv")
                .sourceFileHash("a".repeat(64))
                .sourceRowNumber(2)
                .transformationScenario(Map.of("confidence", 0.95))
                .build();
    }

    private java.util.Set<jakarta.validation.ConstraintViolation<VendorPriceModel>> violations(
            VendorPriceModel model
    ) {
        try (val factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator().validate(model);
        }
    }
}
