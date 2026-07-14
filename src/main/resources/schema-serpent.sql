BEGIN;

DROP SCHEMA IF EXISTS schema_serpent CASCADE;
CREATE SCHEMA schema_serpent;

CREATE TABLE schema_serpent.vendor_price (
    id                       UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    vendor_name              VARCHAR(255)   NOT NULL,
    vendor_product_code      VARCHAR(255)   NOT NULL,
    product_name             VARCHAR(500)   NOT NULL,
    product_details          VARCHAR(2000),
    category                 VARCHAR(255),
    list_price               NUMERIC(19, 4) NOT NULL,
    sale_price               NUMERIC(19, 4) NOT NULL,
    vat_rate                 NUMERIC(5, 2)  NOT NULL,
    currency                 VARCHAR(3)     NOT NULL,
    source_file_name         VARCHAR(1024)  NOT NULL,
    source_file_hash         VARCHAR(64)    NOT NULL,
    source_row_number        INTEGER        NOT NULL,
    transformation_scenario  JSONB          NOT NULL,
    imported_at              TIMESTAMPTZ    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_vendor_price_source_row
        UNIQUE (source_file_hash, source_row_number),
    CONSTRAINT ck_vendor_price_list_price
        CHECK (list_price >= 0),
    CONSTRAINT ck_vendor_price_sale_price
        CHECK (sale_price >= 0),
    CONSTRAINT ck_vendor_price_vat_rate
        CHECK (vat_rate >= 0 AND vat_rate <= 100),
    CONSTRAINT ck_vendor_price_currency
        CHECK (currency = UPPER(currency) AND currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_vendor_price_source_file_hash
        CHECK (source_file_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_vendor_price_source_row_number
        CHECK (source_row_number > 0),
    CONSTRAINT ck_vendor_price_transformation_scenario
        CHECK (jsonb_typeof(transformation_scenario) = 'object')
);

CREATE INDEX ix_vendor_price_product_history
    ON schema_serpent.vendor_price
       (vendor_name, vendor_product_code, imported_at DESC, id DESC);

CREATE INDEX ix_vendor_price_source_file
    ON schema_serpent.vendor_price
       (source_file_name, imported_at DESC);

COMMIT;
