/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.model;

import jakarta.validation.Validation;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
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
                .convertedCurrency("USD")
                .listPriceTry(new BigDecimal("-0.01"))
                .salePriceTry(new BigDecimal("-1"))
                .exchangeRateValue(BigDecimal.ZERO)
                .sourceRowNumber(0)
                .build();

        val properties = violations(model).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());

        assertTrue(properties.containsAll(java.util.Set.of(
                "vendorName", "vendorProductCode", "productName", "listPrice", "salePrice",
                "vatRate", "currency", "convertedCurrency", "importId", "sourceRowNumber",
                "listPriceTry", "salePriceTry", "exchangeRateDate",
                "exchangeRateValue")));
    }

    @Test
    void acceptsVatAndPriceBoundaries() {
        val zeroVat = validModel();
        zeroVat.setVatRate(BigDecimal.ZERO);
        zeroVat.setListPrice(BigDecimal.ZERO);
        zeroVat.setSalePrice(BigDecimal.ZERO);
        zeroVat.setListPriceTry(BigDecimal.ZERO);
        zeroVat.setSalePriceTry(BigDecimal.ZERO);
        val fullVat = validModel();
        fullVat.setVatRate(new BigDecimal("100.00"));

        assertEquals(0, violations(zeroVat).size());
        assertEquals(0, violations(fullVat).size());
    }

    private VendorPriceModel validModel() {
        return VendorPriceModel.builder()
                .id(UUID.randomUUID())
                .importId(UUID.randomUUID())
                .vendorName("Solgar")
                .vendorProductCode("SOL-001")
                .productName("Vitamin C")
                .productDetails("1000 mg")
                .category("Vitamins")
                .listPrice(new BigDecimal("100.00"))
                .salePrice(new BigDecimal("90.00"))
                .vatRate(new BigDecimal("20.00"))
                .currency("TRY")
                .convertedCurrency("TRY")
                .listPriceTry(new BigDecimal("100.00"))
                .salePriceTry(new BigDecimal("90.00"))
                .exchangeRateDate(LocalDate.of(2026, 7, 17))
                .exchangeRateValue(BigDecimal.ONE)
                .sourceRowNumber(2)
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
