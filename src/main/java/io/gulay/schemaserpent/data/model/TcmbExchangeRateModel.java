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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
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
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "tcmb_exchange_rate",
        schema = "schema_serpent",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_tcmb_exchange_rate_date_currency",
                columnNames = {"rate_date", "currency_code"}
        )
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TcmbExchangeRateModel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotNull
    @Column(name = "rate_date", nullable = false)
    private LocalDate rateDate;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$")
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @NotBlank
    @Size(max = 255)
    @Column(name = "currency_name", nullable = false)
    private String currencyName;

    @NotNull
    @Positive
    @Column(name = "unit", nullable = false)
    private Integer unit;

    @Positive
    @Column(name = "forex_buying", precision = 20, scale = 10)
    private BigDecimal forexBuying;

    @Positive
    @Column(name = "forex_selling", precision = 20, scale = 10)
    private BigDecimal forexSelling;

    @Positive
    @Column(name = "banknote_buying", precision = 20, scale = 10)
    private BigDecimal banknoteBuying;

    @Positive
    @Column(name = "banknote_selling", precision = 20, scale = 10)
    private BigDecimal banknoteSelling;

    @Size(max = 50)
    @Column(name = "bulletin_number", length = 50)
    private String bulletinNumber;

    @Column(name = "imported_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime importedAt;
}
