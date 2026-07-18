-- SPDX-FileCopyrightText: 2026 Emre Gülay
-- SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

BEGIN;

DROP SCHEMA IF EXISTS schema_serpent CASCADE;
CREATE SCHEMA schema_serpent;

CREATE TABLE schema_serpent.tcmb_exchange_rate (
    id                       UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    rate_date                DATE            NOT NULL,
    currency_code            VARCHAR(3)      NOT NULL,
    currency_name            VARCHAR(255)    NOT NULL,
    unit                     INTEGER         NOT NULL,
    forex_buying             NUMERIC(20, 10),
    forex_selling            NUMERIC(20, 10),
    banknote_buying          NUMERIC(20, 10),
    banknote_selling         NUMERIC(20, 10),
    bulletin_number          VARCHAR(50),
    imported_at              TIMESTAMPTZ     NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_tcmb_exchange_rate_date_currency
        UNIQUE (rate_date, currency_code),
    CONSTRAINT ck_tcmb_exchange_rate_currency_code
        CHECK (currency_code = UPPER(currency_code) AND currency_code ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_tcmb_exchange_rate_unit
        CHECK (unit > 0),
    CONSTRAINT ck_tcmb_exchange_rate_forex_buying
        CHECK (forex_buying IS NULL OR forex_buying > 0),
    CONSTRAINT ck_tcmb_exchange_rate_forex_selling
        CHECK (forex_selling IS NULL OR forex_selling > 0),
    CONSTRAINT ck_tcmb_exchange_rate_banknote_buying
        CHECK (banknote_buying IS NULL OR banknote_buying > 0),
    CONSTRAINT ck_tcmb_exchange_rate_banknote_selling
        CHECK (banknote_selling IS NULL OR banknote_selling > 0)
);

CREATE TABLE schema_serpent.vendor_price_import (
    id                       UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    source_file_name         VARCHAR(1024)   NOT NULL,
    source_file_hash         VARCHAR(64),
    source_format            VARCHAR(4),
    source_file_size         BIGINT,
    status                   VARCHAR(20)     NOT NULL,
    started_at               TIMESTAMPTZ     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at              TIMESTAMPTZ,
    duration_ms              BIGINT,
    transformation_scenario  JSONB,
    total_rows               BIGINT          NOT NULL DEFAULT 0,
    inserted_rows            BIGINT          NOT NULL DEFAULT 0,
    duplicate_rows           BIGINT          NOT NULL DEFAULT 0,
    rejected_rows            BIGINT          NOT NULL DEFAULT 0,
    skipped_rows             BIGINT          NOT NULL DEFAULT 0,
    error_type               VARCHAR(1000),
    error_message            VARCHAR(2000),
    destination_file_name    VARCHAR(4096),

    CONSTRAINT ck_vendor_price_import_hash
        CHECK (source_file_hash IS NULL OR source_file_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_vendor_price_import_format
        CHECK (source_format IS NULL OR source_format IN ('CSV', 'TSV', 'XLS', 'XLSX')),
    CONSTRAINT ck_vendor_price_import_size
        CHECK (source_file_size IS NULL OR source_file_size >= 0),
    CONSTRAINT ck_vendor_price_import_status
        CHECK (status IN ('PROCESSING', 'COMPLETED', 'PARTIAL', 'FAILED')),
    CONSTRAINT ck_vendor_price_import_duration
        CHECK (duration_ms IS NULL OR duration_ms >= 0),
    CONSTRAINT ck_vendor_price_import_scenario
        CHECK (transformation_scenario IS NULL OR jsonb_typeof(transformation_scenario) = 'object'),
    CONSTRAINT ck_vendor_price_import_counts
        CHECK (total_rows >= 0 AND inserted_rows >= 0 AND duplicate_rows >= 0
            AND rejected_rows >= 0 AND skipped_rows >= 0
            AND total_rows = inserted_rows + duplicate_rows + rejected_rows + skipped_rows),
    CONSTRAINT ck_vendor_price_import_result
        CHECK ((status <> 'COMPLETED' OR rejected_rows = 0)
            AND (status <> 'PARTIAL' OR rejected_rows > 0)),
    CONSTRAINT ck_vendor_price_import_timestamps
        CHECK ((status = 'PROCESSING' AND finished_at IS NULL AND duration_ms IS NULL)
            OR (status <> 'PROCESSING' AND finished_at IS NOT NULL AND duration_ms IS NOT NULL)),
    CONSTRAINT ck_vendor_price_import_completion_metadata
        CHECK (status IN ('PROCESSING', 'FAILED')
            OR (source_file_hash IS NOT NULL AND transformation_scenario IS NOT NULL))
);

CREATE TABLE schema_serpent.vendor_price (
    id                       UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    import_id                UUID           NOT NULL,
    vendor_name              VARCHAR(255)   NOT NULL,
    vendor_product_code      VARCHAR(255)   NOT NULL,
    product_name             VARCHAR(500)   NOT NULL,
    product_details          VARCHAR(2000),
    category                 VARCHAR(255),
    list_price               NUMERIC(19, 4) NOT NULL,
    sale_price               NUMERIC(19, 4) NOT NULL,
    vat_rate                 NUMERIC(5, 2)  NOT NULL,
    currency                 VARCHAR(3)     NOT NULL,
    converted_currency       VARCHAR(3)     NOT NULL,
    list_price_try           NUMERIC(19, 4) NOT NULL,
    sale_price_try           NUMERIC(19, 4) NOT NULL,
    exchange_rate_date       DATE           NOT NULL,
    exchange_rate_value      NUMERIC(20, 10) NOT NULL,
    source_row_number        INTEGER        NOT NULL,
    imported_at              TIMESTAMPTZ    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_vendor_price_source_row
        UNIQUE (import_id, source_row_number),
    CONSTRAINT ck_vendor_price_list_price
        CHECK (list_price >= 0),
    CONSTRAINT ck_vendor_price_sale_price
        CHECK (sale_price >= 0),
    CONSTRAINT ck_vendor_price_list_price_try
        CHECK (list_price_try >= 0),
    CONSTRAINT ck_vendor_price_sale_price_try
        CHECK (sale_price_try >= 0),
    CONSTRAINT ck_vendor_price_exchange_rate_value
        CHECK (exchange_rate_value > 0),
    CONSTRAINT ck_vendor_price_vat_rate
        CHECK (vat_rate >= 0 AND vat_rate <= 100),
    CONSTRAINT ck_vendor_price_currency
        CHECK (currency = UPPER(currency) AND currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_vendor_price_converted_currency
        CHECK (converted_currency = 'TRY'),
    CONSTRAINT ck_vendor_price_source_row_number
        CHECK (source_row_number > 0),
    CONSTRAINT fk_vendor_price_import
        FOREIGN KEY (import_id)
        REFERENCES schema_serpent.vendor_price_import (id),
    CONSTRAINT fk_vendor_price_exchange_rate
        FOREIGN KEY (exchange_rate_date, currency)
        REFERENCES schema_serpent.tcmb_exchange_rate (rate_date, currency_code),
    CONSTRAINT fk_vendor_price_converted_exchange_rate
        FOREIGN KEY (exchange_rate_date, converted_currency)
        REFERENCES schema_serpent.tcmb_exchange_rate (rate_date, currency_code)
);

CREATE INDEX ix_tcmb_exchange_rate_currency_history
    ON schema_serpent.tcmb_exchange_rate
       (currency_code, rate_date DESC);

CREATE INDEX ix_vendor_price_import_started
    ON schema_serpent.vendor_price_import
       (started_at DESC, id DESC);

CREATE INDEX ix_vendor_price_import_status_started
    ON schema_serpent.vendor_price_import
       (status, started_at DESC);

CREATE INDEX ix_vendor_price_import_source_hash
    ON schema_serpent.vendor_price_import
       (source_file_hash, id)
    WHERE source_file_hash IS NOT NULL;

CREATE INDEX ix_vendor_price_product_history
    ON schema_serpent.vendor_price
       (vendor_name, vendor_product_code, imported_at DESC, id DESC);

CREATE INDEX ix_vendor_price_exchange_rate
    ON schema_serpent.vendor_price
       (exchange_rate_date DESC, currency);

COMMIT;
