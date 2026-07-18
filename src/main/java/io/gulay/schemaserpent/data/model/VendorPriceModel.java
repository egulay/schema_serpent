/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
        name = "vendor_price",
        schema = "schema_serpent",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_vendor_price_source_row",
                columnNames = {"import_id", "source_row_number"}
        )
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VendorPriceModel {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotNull
    @Column(name = "import_id", nullable = false)
    private UUID importId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "import_id", nullable = false, insertable = false, updatable = false)
    private VendorPriceImportModel importExecution;

    @NotBlank
    @Size(max = 255)
    @Column(name = "vendor_name", nullable = false)
    private String vendorName;

    @NotBlank
    @Size(max = 255)
    @Column(name = "vendor_product_code", nullable = false)
    private String vendorProductCode;

    @NotBlank
    @Size(max = 500)
    @Column(name = "product_name", nullable = false, length = 500)
    private String productName;

    @Size(max = 2000)
    @Column(name = "product_details", length = 2000)
    private String productDetails;

    @Size(max = 255)
    @Column(name = "category")
    private String category;

    @NotNull
    @DecimalMin("0.0000")
    @Column(name = "list_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal listPrice;

    @NotNull
    @DecimalMin("0.0000")
    @Column(name = "sale_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal salePrice;

    @NotNull
    @DecimalMin("0.00")
    @DecimalMax("100.00")
    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$")
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @NotBlank
    @Pattern(regexp = "^TRY$")
    @Column(name = "converted_currency", nullable = false, length = 3)
    private String convertedCurrency;

    @NotNull
    @DecimalMin("0.0000")
    @Column(name = "list_price_try", nullable = false, precision = 19, scale = 4)
    private BigDecimal listPriceTry;

    @NotNull
    @DecimalMin("0.0000")
    @Column(name = "sale_price_try", nullable = false, precision = 19, scale = 4)
    private BigDecimal salePriceTry;

    @NotNull
    @Column(name = "exchange_rate_date", nullable = false)
    private LocalDate exchangeRateDate;

    @NotNull
    @DecimalMin(value = "0.0000000001")
    @Column(name = "exchange_rate_value", nullable = false, precision = 20, scale = 10)
    private BigDecimal exchangeRateValue;

    @NotNull
    @Positive
    @Column(name = "source_row_number", nullable = false)
    private Integer sourceRowNumber;

    @Column(name = "imported_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime importedAt;
}
