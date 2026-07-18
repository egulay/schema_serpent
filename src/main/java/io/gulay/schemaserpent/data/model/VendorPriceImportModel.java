/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "vendor_price_import", schema = "schema_serpent")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VendorPriceImportModel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotBlank
    @Size(max = 1024)
    @Column(name = "source_file_name", nullable = false, length = 1024)
    private String sourceFileName;

    @Pattern(regexp = "^[0-9a-f]{64}$")
    @Column(name = "source_file_hash", length = 64)
    private String sourceFileHash;

    @Pattern(regexp = "^(CSV|TSV|XLS|XLSX)$")
    @Column(name = "source_format", length = 4)
    private String sourceFormat;

    @Min(0)
    @Column(name = "source_file_size")
    private Long sourceFileSize;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private VendorPriceImportStatus status;

    @NotNull
    @Column(name = "started_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @Min(0)
    @Column(name = "duration_ms")
    private Long durationMs;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "transformation_scenario", columnDefinition = "jsonb")
    private Map<String, Object> transformationScenario;

    @NotNull
    @Min(0)
    @Column(name = "total_rows", nullable = false)
    private Long totalRows;

    @NotNull
    @Min(0)
    @Column(name = "inserted_rows", nullable = false)
    private Long insertedRows;

    @NotNull
    @Min(0)
    @Column(name = "duplicate_rows", nullable = false)
    private Long duplicateRows;

    @NotNull
    @Min(0)
    @Column(name = "rejected_rows", nullable = false)
    private Long rejectedRows;

    @NotNull
    @Min(0)
    @Column(name = "skipped_rows", nullable = false)
    private Long skippedRows;

    @Size(max = 1000)
    @Column(name = "error_type", length = 1000)
    private String errorType;

    @Size(max = 2000)
    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Size(max = 4096)
    @Column(name = "destination_file_name", length = 4096)
    private String destinationFileName;

    @Builder.Default
    @OneToMany(mappedBy = "importExecution", fetch = FetchType.LAZY)
    private List<VendorPriceModel> prices = new ArrayList<>();
}
