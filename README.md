> [!WARNING]
> 🇹🇷 **Önemli Telif ve Lisans Bildirimi**
>
> Copyright © 2026 Emre Gülay.
>
> Bu projenin kaynak kodu, yalnızca PolyForm Noncommercial License 1.0.0 kapsamında izin verilen ticari olmayan amaçlarla kamuya açık olarak paylaşılmaktadır.
>
> Projenin veya türevlerinin ticari bir üründe kullanılması, ücretli bir hizmet kapsamında sunulması, yeniden markalanarak satılması ya da ticari amaçla dağıtılması için eser sahibinden önceden yazılı izin alınması gerekir.
>
> Zorunlu telif ve lisans bildirimleri projenin kopyalarıyla birlikte korunmalıdır.
>
> Git geçmişi, commit kimlikleri, yayın tarihleri ve kamuya açık proje kayıtları eser sahipliğinin ve geliştirme sürecinin delili olarak muhafaza edilmektedir. Şüpheli ihlaller ilgili platformlara bildirilebilir ve yürürlükteki hukuk kapsamında takip edilebilir.
>
> Ticari kullanım izni için proje sahibiyle iletişime geçebilirsiniz. Bu açıklama bilgilendirme amaçlıdır; hukuki kullanım şartlarını kök dizindeki [`LICENSE`](LICENSE) dosyası belirler.
>
> 🇬🇧 **Important Copyright and License Notice**
>
> Copyright © 2026 Emre Gülay.
>
> This project is publicly available only for noncommercial purposes permitted by the PolyForm Noncommercial License 1.0.0.
>
> Using the project or its derivatives in a commercial product, offering it as part of a paid service, commercially rebranding or reselling it, or commercially distributing it requires prior written permission from the copyright holder.
>
> Required copyright and license notices must be preserved with copies of the project.
>
> Git history, commit identifiers, release dates, and public repository records are retained as evidence of authorship and development history. Suspected violations may be reported to relevant platforms and pursued under applicable law.
>
> Contact the repository owner for commercial permission. This notice is a summary; the root [`LICENSE`](LICENSE) file controls the legal terms.

# Schema Serpent

Schema Serpent is a Java 17/Spring Boot training project that imports inconsistent vendor price lists into a normalized PostgreSQL parent-child schema. It uses an LLM to infer a deterministic transformation scenario from a small file preview, executes that scenario in Java, converts prices to TRY with stored TCMB rates, and exposes price, import-execution, and currency reporting through Model Context Protocol (MCP) tools.

The domain is an imaginary pharmacy retailer. The sample catalog contains products a pharmacy might sell without including prescription or over-the-counter medicine prices: vitamins, supplements, dermocosmetics, oral care, baby care, first-aid supplies, orthopedic products, personal-care products, and devices such as thermometers, nebulizers, pulse oximeters, and blood-pressure monitors.

The project is intentionally designed to demonstrate a difficult integration problem:

> Different vendors describe the same business data using different column names, positions, units, decimal formats, currencies, abbreviations, and file formats.

Schema Serpent asks an LLM to describe the mapping, but the LLM does **not** transform every source row. Java validates the proposed scenario and executes the transformations locally, which keeps imports deterministic, auditable, and inexpensive.

## Main features

- Watches one import directory continuously.
- Supports `.csv`, `.tsv`, `.xls`, and `.xlsx` files.
- Waits for a new file to become stable before opening it.
- Extracts headers and up to the first 20 data rows as an LLM preview.
- Generates a reusable JSON transformation scenario once per file.
- Stores one import-execution record containing file metadata, scenario, lifecycle timestamps, duration, counters, and final result.
- Validates, canonicalizes, dry-runs, and, when necessary, repairs the scenario before importing.
- Streams complete files through bounded Java chunks and never materializes the full source dataset.
- Retries transient file and database chunk failures and resumes exact-file reimports from missing source rows.
- Processes up to eight files concurrently while limiting local LLM requests to one at a time.
- Prevents duplicate source rows by resolving the parent import's SHA-256 hash together with the child source row number.
- Preserves price history: a product may appear in files imported on different dates.
- Fetches and stores TCMB indicative bulletins and selects the latest stored rate on or before the applicable date.
- Stores list and sale prices in both their source currency and TRY for comparable reporting.
- Provides bounded historical TCMB comparisons without accepting arbitrary SQL or backfilling missing dates.
- Archives completed or partially completed files and quarantines failed files.
- Writes import manifests and rejected-row details to the filesystem.
- Provides safe dynamic reporting through MCP without accepting arbitrary SQL.

## Technology stack

| Technology | Purpose |
|---|---|
| Java 17 | Application and deterministic transformation runtime |
| Spring Boot 4.1 | Application configuration and lifecycle |
| Spring AI 2.0 | Streamable HTTP MCP server and tool registration |
| OpenAI Java SDK 4.41 | OpenAI-compatible Responses API client |
| LM Studio or OpenAI | Transformation-scenario generation and assistant operations |
| PostgreSQL | Normalized vendor-price history and TCMB bulletin history |
| Spring JDBC | Parameterized reports, rate retrieval, upserts, and batch inserts |
| Spring Data JPA/Hibernate | Entity mapping and schema validation |
| Spring scheduling and RestClient | Scheduled TCMB bulletin retrieval |
| Apache POI event APIs | Streaming XLS records and XLSX SAX events with bounded memory |
| Apache Commons CSV | CSV and TSV parsing |
| Jackson | Scenario, MCP, manifest, and JSONB serialization |
| Lombok | Boilerplate reduction and immutable local variables with `val` |
| Maven | Build and dependency management |

## Processing flow

```mermaid
flowchart TD
    A["Vendor drops CSV, TSV, XLS, or XLSX"] --> A1["Create PROCESSING import execution"]
    A1 --> B["Filesystem listener waits for stable size and timestamp"]
    B --> C["Read headers and preview rows"]
    C --> C1["Store file hash, format, and size on import"]
    C1 --> D["Send preview and target contract to configured LLM"]
    D --> E["Receive TransformationScenario JSON"]
    E --> F["Canonicalize source columns and validate scenario"]
    F --> G["Dry-run scenario against preview"]
    G -->|"invalid JSON or semantics"| H["One LLM repair attempt"]
    H --> F
    G -->|"valid"| X["Store scenario once on import"]
    X --> W["Ensure an applicable TCMB bulletin is available"]
    W --> I["Stream source rows into bounded chunks"]
    I --> J["Transform and validate rows in Java"]
    J --> Q["Resolve latest stored bulletin on or before the import date"]
    Q --> R["Normalize ForexSelling by quoted Unit"]
    R --> K["Calculate TRY prices, insert child rows, and update import counters"]
    K -->|"transient failure exhausted"| L
    K -->|"next chunk"| I
    J --> L["Write rejected rows as JSONL"]
    K --> M["Finalize COMPLETED or PARTIAL import with finish time and duration"]
    M --> N["Move source file to archive"]
    F -->|"unrecoverable failure"| O["Finalize FAILED import and move file to error"]
    K --> P["MCP reporting over normalized price history"]
    M --> P1["MCP import history and scenario details"]
    S["00:01 and 16:00 Istanbul schedules"] --> T["Fetch and securely parse TCMB today.xml"]
    T --> U["Use XML bulletin date and upsert currency rows plus synthetic TRY"]
    W -->|"today missing and not checked"| T
    U -. "waiting import resumes" .-> I
    U --> V["Conversion, daily-rate listing, and bounded historical-report MCP tools"]
```

The LLM is called for scenario generation, not once per row. File size does not increase the number of scenario-generation calls: each file requires only one accepted scenario, plus at most one parsing repair and one semantic repair when needed.

## Project directories

```text
Schema Serpent/
├── import/          # files waiting to be processed
├── archive/         # completed and partial source files
├── error/           # failed source files
├── logs/imports/    # one JSON manifest per import attempt
├── rejected/        # rejected source rows as JSON Lines
├── test-data/       # committed repeatable sample files
└── src/main/resources/schema-serpent.sql
```

When the packaged JAR starts, relative paths are resolved against the directory containing the JAR. During an IntelliJ or Maven run, they resolve against the working directory. Missing runtime directories are created automatically.

## Prerequisites

- Java 17
- PostgreSQL 14 or later
- LM Studio with an OpenAI-compatible model, or an OpenAI API key
- `curl` and `jq` for `test-mcp.sh`
- Node.js/`npx` only when using the local Claude Desktop bridge described below

## Database setup

The DDL file deliberately drops and recreates the `schema_serpent` schema. Do not run it against a schema containing data you need to preserve.

Start PostgreSQL with Docker:

```bash
docker run --name schema-serpent-postgres \
  -e POSTGRES_DB=schema_serpent \
  -e POSTGRES_USER=postgres \
  -e POSTGRES_PASSWORD=postgres \
  -p 5432:5432 \
  -d postgres:latest
```

Apply the DDL:

```bash
docker exec -i schema-serpent-postgres \
  psql -U postgres -d schema_serpent \
  < src/main/resources/schema-serpent.sql
```

`spring.sql.init.mode` is set to `never`, so the application does not automatically execute this destructive DDL.

Default connection settings:

```text
URL:      jdbc:postgresql://localhost:5432/schema_serpent
Username: postgres
Password: postgres
Schema:   schema_serpent
```

Override them when needed:

```bash
export DB_URL='jdbc:postgresql://localhost:5432/schema_serpent'
export DB_USERNAME='postgres'
export DB_PASSWORD='postgres'
```

## TCMB exchange-rate lifecycle

The service reads the official TCMB [`today.xml`](https://www.tcmb.gov.tr/kurlar/today.xml) indicative bulletin. It runs a refresh at `00:01` and another at `16:00`, both in `Europe/Istanbul`. The second schedule captures the business-day bulletin after its expected publication time. TCMB does not publish a new bulletin on weekends or holidays.

```yaml
schema-serpent:
  tcmb:
    source-url: https://www.tcmb.gov.tr/kurlar/today.xml
    connect-timeout: 5s
    read-timeout: 15s
    time-zone: Europe/Istanbul
    midnight-refresh-cron: "0 1 0 * * *"
    afternoon-refresh-cron: "0 0 16 * * *"
```

The implemented lifecycle is:

1. A scheduled or import-triggered refresh downloads `today.xml` with configured connection and read timeouts.
2. Java parses the XML with DTDs and external entities disabled.
3. The date inside the XML is authoritative. A Saturday fetch may therefore store Friday's bulletin date rather than Saturday's fetch date.
4. Currency rows are upserted by `(rate_date, currency_code)`. Repeated refreshes of the same bulletin do not create duplicate history.
5. A synthetic `TRY` row with `Unit=1` and rates of `1` is stored for the same bulletin.
6. Before an import, the service checks rate availability for the Istanbul calendar date. At most one guarded fetch attempt is made per running application instance for that date, even when several files are processed concurrently.
7. The import selects the newest stored bulletin whose `rate_date` is on or before the import date. Weekend and holiday imports consequently use the previous working-day bulletin.
8. Vendor-price conversion uses the TCMB `ForexSelling` value divided by TCMB's quoted `Unit`. This is important for currencies such as JPY that may be quoted per 100 units.
9. `list_price_try` and `sale_price_try` are rounded to four decimal places with `HALF_UP`. The effective bulletin date and normalized rate are copied to each vendor-price row.

For example, at Monday `00:01`, `today.xml` may still contain Friday's bulletin. An import can use Friday's rate; the `16:00` refresh can then store Monday's newly published bulletin. The application never labels Friday's bulletin as Monday's rate.

If TCMB is temporarily unavailable but an earlier stored bulletin exists on or before the import date, the import uses that stored working-day bulletin and logs a warning. If no applicable bulletin exists at all, the file-level import fails. If a bulletin exists but a particular row's original currency has no usable `ForexSelling` value, only that row is rejected and written to the rejected-row audit.

Conversion example:

```text
TCMB USD ForexSelling = 47.0705, Unit = 1
Normalized USD rate   = 47.0705 / 1 = 47.0705 TRY per USD
Source list price     = 10.00 USD
Stored list_price_try = 10.00 × 47.0705 = 470.7050 TRY
```

The normalized quote is cached by currency while a file is processed. TCMB and PostgreSQL are not queried once per vendor row.

## AI provider setup

### LM Studio

LM Studio is the default provider:

```yaml
schema-serpent:
  ai:
    provider: lm-studio
    max-concurrent-requests: 1
    retry-attempts: 3
    retry-delay: 2s
    lm-studio:
      base-url: http://localhost:1234/v1
      model: unsloth/Qwen3-Coder-30B-A3B-Instruct-GGUF
```

Load the configured model in LM Studio and start its local OpenAI-compatible server before starting Schema Serpent. A 16K–32K context window is sufficient for the included prompts and previews. Keeping `max-concurrent-requests` at `1` prevents several file workers from exhausting a local model's context/KV-cache capacity simultaneously.

### OpenAI

Change the provider in `application.yml`:

```yaml
schema-serpent:
  ai:
    provider: openai
```

Export the key before starting the application:

```bash
export OPENAI_API_KEY='your-api-key'
```

The key is read through `${OPENAI_API_KEY}` and should not be committed to Git.

## Build and run

Run from IntelliJ, or use Maven:

```bash
./mvnw clean package
java -jar target/schema-serpent-0.0.1-SNAPSHOT.jar
```

The default application and MCP port is `8080`. Override it with:

```bash
export SERVER_PORT=8081
```

## Import test data

The repository includes four synthetic but meaningful pharmacy-retail files with exactly 1,000 data rows each:

```text
test-data/pharmacy_vendor_prices.csv
test-data/pharmacy_vendor_prices.tsv
test-data/pharmacy_vendor_prices.xls
test-data/pharmacy_vendor_prices.xlsx
```

Copy all files into the watched directory:

```bash
cp test-data/pharmacy_vendor_prices.{csv,tsv,xls,xlsx} import/
```

Use `cp`, not `mv`, so the committed source files remain available for repeated tests.

The listener supports eight file workers, but AI calls are serialized by default. Files may begin processing concurrently while waiting their turn for scenario generation.

On the first run after recreating the schema, the service needs access to TCMB before it can import prices because no fallback bulletin exists yet. Later imports can use an applicable bulletin already stored in PostgreSQL when TCMB is temporarily unavailable.

After a clean import, `vendor_price` contains 4,000 rows and `vendor_price_import` contains four completed
execution rows:

```sql
SELECT i.source_file_name, COUNT(p.id) AS imported_prices
FROM schema_serpent.vendor_price_import i
LEFT JOIN schema_serpent.vendor_price p ON p.import_id = i.id
WHERE i.status IN ('COMPLETED', 'PARTIAL')
GROUP BY i.id, i.source_file_name, i.started_at
ORDER BY i.started_at;
```

Running the same four files again tests idempotency. The price-row count remains 4,000 because identical source
rows are found by joining price rows to import executions with the same `source_file_hash` and are counted as
duplicates rather than inserted again. Four additional import-execution rows record the repeated attempts,
their duplicate counts, and durations.

## Source schema examples

The sample files intentionally represent four different vendor layouts.

### CSV: localized decimal prices

```text
Supplier Name,Item No,Product Description,Pack / Details,Department,RRP,Net Sale,VAT %,Money
VitaWell,VIT-000001,Vitamin C,500 mg 60 tablets; immune support supplement,Supplements,"44,70","41,60",10,TL
```

Example mapping:

| Source | Target | Transformation |
|---|---|---|
| `Supplier Name` | `vendor_name` | `TRIM` |
| `Item No` | `vendor_product_code` | `TRIM`; preserve leading zeroes |
| `Product Description` | `product_name` | `TRIM`, `NORMALIZE_WHITESPACE` |
| `Pack / Details` | `product_details` | `TRIM` |
| `Department` | `category` | `TRIM` |
| `RRP` | `list_price` | `PARSE_DECIMAL` with decimal separator `,` |
| `Net Sale` | `sale_price` | `PARSE_DECIMAL` with decimal separator `,` |
| `VAT %` | `vat_rate` | `PARSE_PERCENT` with `inputMode=PERCENT` |
| `Money` | `currency` | `NORMALIZE_CURRENCY`, for example `TL → TRY` |

### TSV: prices expressed as integer cents

```text
BRAND  STOCK_REF  ITEM  SHORT_INFO  PRODUCT_GROUP  CATALOGUE_CENTS  DEAL_CENTS  TAX_FRACTION  CURR
VitaWell  VIT-000001  Vitamin C  ...  Supplements  4686  4002  0.10  TRY
```

Example transformations:

```text
CATALOGUE_CENTS → PARSE_DECIMAL → MULTIPLY factor 0.01 → list_price
DEAL_CENTS      → PARSE_DECIMAL → MULTIPLY factor 0.01 → sale_price
TAX_FRACTION    → PARSE_PERCENT inputMode FRACTION    → vat_rate
```

### XLSX: reordered typed values and symbols

```text
Final Price (VAT incl.) | Currency Symbol | Maker | Product Code | Product Name |
Additional Details | VAT Fraction | Category | List Price
```

Examples:

```text
Final Price (VAT incl.) → sale_price
Maker                   → vendor_name
VAT Fraction 0.20       → PARSE_PERCENT inputMode FRACTION → 20
₺ / € / $               → TRY / EUR / USD
```

### XLS: Turkish legacy headings and decorated values

```text
KDV Oranı | Ürün Grubu | Ürün Açıklaması | Üretici / Marka | Ürün Kodu |
Liste Fiyatı | Satış Fiyatı | Para Birimi | Kısa Detay
```

Examples:

```text
"%20"          → PARSE_PERCENT inputMode PERCENT → 20
"1.234,50 TL"  → PARSE_DECIMAL                  → 1234.50
"Türk Lirası"  → NORMALIZE_CURRENCY             → TRY
"Euro"         → NORMALIZE_CURRENCY             → EUR
"US Dollar"    → NORMALIZE_CURRENCY             → USD
```

The exact scenario is generated for each import execution and stored once in the parent `vendor_price_import.transformation_scenario` JSONB column.

## Supported transformation scenario

### Target fields

```text
VENDOR_NAME
VENDOR_PRODUCT_CODE
PRODUCT_NAME
PRODUCT_DETAILS
CATEGORY
LIST_PRICE
SALE_PRICE
VAT_RATE
CURRENCY
```

Required targets are vendor name, vendor product code, product name, list price, sale price, VAT rate, and currency. Product details and category are optional.

### Source strategies

| Strategy | Meaning |
|---|---|
| `SINGLE` | Read one source column |
| `FIRST_NON_BLANK` | Use the first populated value from several columns |
| `CONCAT` | Join several source columns with a separator |
| `LITERAL` | Use a value established by reliable file context |

### Operations

| Operation | Purpose |
|---|---|
| `TRIM` | Remove leading and trailing whitespace |
| `NORMALIZE_WHITESPACE` | Collapse repeated whitespace |
| `UPPERCASE` / `LOWERCASE` | Normalize case |
| `TITLE_CASE` | Convert words to title case |
| `NULL_IF_EMPTY` | Convert blank text to `null` |
| `NULL_IF_IN` | Convert configured sentinel values such as `N/A` to `null` |
| `LOOKUP` | Map abbreviations, names, symbols, or vendor-specific codes |
| `REGEX_EXTRACT` | Extract a configured regular-expression group |
| `REGEX_REPLACE` | Replace text matching a regular expression |
| `PARSE_DECIMAL` | Parse localized numbers, grouping separators, symbols, and negative parentheses |
| `PARSE_PERCENT` | Parse whole percentages or fractional rates |
| `NORMALIZE_CURRENCY` | Convert currency symbols/names to uppercase ISO codes |
| `MULTIPLY` | Apply a numeric factor, for example cents × `0.01` |
| `ROUND` | Round to a configured scale and rounding mode |

Java also enforces target invariants. Currency aliases such as `TL`, `₺`, `Türk Lirası`, `$`, `US Dollar`, `€`, `Euro`, and `£` are normalized even if the LLM omits that step. Standard decimal grouping can be inferred when a scenario omits it.

### Row filters

Row filters may combine conditions with `AND` or `OR`. Supported condition operators are:

```text
IS_EMPTY, IS_NOT_EMPTY, EQ, NE, CONTAINS, STARTS_WITH, ENDS_WITH,
MATCHES, IN, NOT_IN
```

They are intended for non-product rows such as titles, repeated headers, totals, or footers. Filtered rows are recorded as skipped, not rejected.

### Scenario example

```json
{
  "sheetName": null,
  "headerRow": 1,
  "mappings": [
    {
      "target": "LIST_PRICE",
      "sourceStrategy": "SINGLE",
      "sources": [{ "index": 5, "name": "RRP" }],
      "literal": null,
      "separator": null,
      "steps": [
        {
          "operation": "PARSE_DECIMAL",
          "parameters": { "decimalSeparator": ",", "removeNonNumeric": "true" },
          "lookup": {},
          "values": []
        },
        {
          "operation": "ROUND",
          "parameters": { "scale": "4", "roundingMode": "HALF_UP" },
          "lookup": {},
          "values": []
        }
      ]
    }
  ],
  "rowFilters": [],
  "confidence": 0.95,
  "warnings": []
}
```

The complete scenario must include every required target mapping; the shortened example above focuses on one field.

## Scenario safety and repair

LLM output is treated as untrusted input:

1. JSON is parsed into a restricted Java model.
2. Source column names and indexes are reconciled against actual headers.
3. Unknown operations and targets cannot be deserialized into the enum contract.
4. Mapping, step, filter, condition, and regex limits are enforced.
5. Required fields and confidence are validated.
6. The scenario is dry-run against preview rows.
7. Malformed JSON receives one repair request.
8. A structurally valid scenario that fails preview transformation receives one semantic repair request.
9. No arbitrary JavaScript, Java, expression language, or SQL from the LLM is executed.

## Target PostgreSQL schema

Every file-processing attempt creates one row in `schema_serpent.vendor_price_import`:

| Column | Type | Meaning |
|---|---|---|
| `id` | UUID | Import-execution identifier |
| `source_file_name` | VARCHAR(1024) | Original source filename |
| `source_file_hash` | VARCHAR(64) | Lowercase SHA-256 hash; nullable when failure occurs before hashing |
| `source_format` | VARCHAR(4) | `CSV`, `TSV`, `XLS`, or `XLSX` |
| `source_file_size` | BIGINT | Stable source size in bytes |
| `status` | VARCHAR(20) | `PROCESSING`, `COMPLETED`, `PARTIAL`, or `FAILED` |
| `started_at` | TIMESTAMPTZ | Time the import execution started |
| `finished_at` | TIMESTAMPTZ | Time the execution reached a final state |
| `duration_ms` | BIGINT | Elapsed execution time in milliseconds |
| `transformation_scenario` | JSONB | Complete generated scenario, stored once per import |
| `total_rows` | BIGINT | Source data rows processed |
| `inserted_rows` | BIGINT | New price rows inserted |
| `duplicate_rows` | BIGINT | Rows already present or conflicting at insert time |
| `rejected_rows` | BIGINT | Rows rejected by transformation, conversion, or exhausted chunk operations |
| `skipped_rows` | BIGINT | Non-product rows skipped by scenario filters |
| `error_type` | VARCHAR(1000) | Final exception class for a failed import |
| `error_message` | VARCHAR(2000) | Bounded final failure message |
| `destination_file_name` | VARCHAR(4096) | Collision-resistant archive or error filename |

The row is created as `PROCESSING` before file-stability waiting begins. File identity metadata is attached after preview reading and hashing, before the LLM request; the scenario is attached after validation. Counters are updated as chunks finish, and the final transition records `finished_at`, `duration_ms`, and either `COMPLETED`, `PARTIAL`, or `FAILED`. Detailed rejected-row content remains in the matching filesystem JSONL file; PostgreSQL stores the rejection count.

All accepted source rows converge on the child table `schema_serpent.vendor_price`:

| Column | Type | Meaning |
|---|---|---|
| `id` | UUID | Database row identifier |
| `import_id` | UUID | Parent import execution that inserted this row |
| `vendor_name` | VARCHAR(255) | Brand, maker, supplier, or vendor |
| `vendor_product_code` | VARCHAR(255) | Vendor-specific product code |
| `product_name` | VARCHAR(500) | Normalized product name |
| `product_details` | VARCHAR(2000) | Pack, size, strength, color, or short description |
| `category` | VARCHAR(255) | Product category |
| `list_price` | NUMERIC(19,4) | Non-negative list price |
| `sale_price` | NUMERIC(19,4) | Non-negative sale price, already including VAT |
| `vat_rate` | NUMERIC(5,2) | VAT percentage from 0 through 100 |
| `currency` | VARCHAR(3) | Original uppercase currency code from the vendor price |
| `converted_currency` | VARCHAR(3) | Converted-price currency, constrained to `TRY` |
| `list_price_try` | NUMERIC(19,4) | List price converted to TRY |
| `sale_price_try` | NUMERIC(19,4) | Sale price converted to TRY |
| `exchange_rate_date` | DATE | Effective TCMB working-day bulletin date |
| `exchange_rate_value` | NUMERIC(20,10) | Normalized ForexSelling TRY rate used |
| `source_row_number` | INTEGER | Original one-based source row number |
| `imported_at` | TIMESTAMPTZ | Database-generated import timestamp |

`import_id` is a foreign key to `vendor_price_import`. The filename, SHA-256 hash, scenario, and lifecycle metadata are therefore not repeated for every price. Vendor-price reporting joins the parent when `importId`, `sourceFileName`, `sourceFileHash`, or `transformationScenario` is requested.

`(import_id, source_row_number)` is unique within an execution. Cross-execution idempotency compares the parent `source_file_hash` through a join. Inserts for the same hash are serialized with a PostgreSQL transaction-scoped advisory lock and use an atomic existence check, so concurrently submitted copies cannot insert the same source row twice. Reimporting unchanged bytes still creates a new import-execution record while skipping price rows already inserted by an earlier execution.

The two currency identities and the effective rate date are enforced with foreign keys to the same TCMB bulletin: `(exchange_rate_date, currency)` validates the original currency, while `(exchange_rate_date, converted_currency)` validates the synthetic TRY rate.

`schema_serpent.tcmb_exchange_rate` stores bulletin history:

| Column | Type | Meaning |
|---|---|---|
| `id` | UUID | Exchange-rate row identifier |
| `rate_date` | DATE | Authoritative date contained in the TCMB XML bulletin |
| `currency_code` | VARCHAR(3) | TCMB currency code, plus the synthetic `TRY` code |
| `currency_name` | VARCHAR(255) | TCMB currency name or `TURKISH LIRA` |
| `unit` | INTEGER | Number of currency units represented by the quoted TCMB values |
| `forex_buying` | NUMERIC(20,10) | Indicative ForexBuying value; nullable when TCMB does not publish it |
| `forex_selling` | NUMERIC(20,10) | Indicative ForexSelling value; nullable when TCMB does not publish it |
| `banknote_buying` | NUMERIC(20,10) | Indicative banknote buying value; nullable |
| `banknote_selling` | NUMERIC(20,10) | Indicative banknote selling value; nullable |
| `bulletin_number` | VARCHAR(50) | TCMB bulletin identifier when supplied |
| `imported_at` | TIMESTAMPTZ | Timestamp when that bulletin/currency row was first inserted locally |

`(rate_date, currency_code)` is unique. An upsert refreshes published values without changing the original database-generated `imported_at` timestamp.

## Chunking and concurrency

Default ingestion configuration:

```yaml
parallelism: 8
queue-capacity: 256
chunk-size: 500
chunk-retry-attempts: 3
chunk-retry-delay: 1s
stability-check-interval: 1s
required-stable-checks: 2
```

- At most eight files are processed concurrently.
- The bounded queue prevents unlimited pending-file growth.
- CSV and TSV records are parsed directly from a buffered character stream.
- XLSX uses POI's SAX/event reader and read-only shared-string table; the ZIP workbook and full sheet are never loaded into the POI workbook model.
- XLS uses POI's HSSF event-record reader rather than `HSSFWorkbook` during application imports.
- Preview extraction uses the same streaming readers and stops after the header plus 20 data rows.
- Each in-memory source chunk contains at most 500 rows.
- Before importing rows, the service calculates SHA-256 through a sequential pass over the source, then reopens the file for sequential parsing. Large files therefore require complete-file I/O but are not retained as a full in-memory dataset.
- The LLM receives only the header and preview rows. All remaining rows are transformed locally by Java as their bounded chunks are read.
- A transient I/O operation is attempted up to three times total. A retry reopens the source and ignores rows through the last completed in-process chunk checkpoint.
- A transient PostgreSQL chunk operation is attempted up to three times total with a one-second delay.
- If all database retries are exhausted, that chunk's rows are written to the rejected JSONL audit and processing continues with the next readable chunk.
- Three consecutive chunks that exhaust all retries trip a safety stop: the file is quarantined instead of generating an unbounded rejected-row log during a prolonged database outage. Earlier committed chunks remain resumable.
- Batch inserts use `ON CONFLICT DO NOTHING` against `(import_id, source_row_number)` as an intra-execution safeguard.
- Before transforming a chunk, the service joins price rows to import executions with the same parent SHA-256 hash and queries only that chunk's source-row range. Rows already committed from identical file bytes are skipped.
- The final insert repeats that cross-execution existence check while holding a transaction-scoped advisory lock derived from the parent hash, protecting identical files that are processed concurrently.
- If the process stops halfway through a file, the source remains in `import/`. Startup scanning streams it again from the beginning, while the source hash and per-chunk row-range lookup skip rows that were already committed. Resume is logical database resume, not a persisted byte offset into the source file.
- On startup, unfinished database executions left in `PROCESSING` by an earlier hard stop are finalized as `FAILED` with `APPLICATION_RESTART` before source files are rescanned and assigned fresh execution rows.
- Re-dropping the exact same file repeats preview/scenario validation and hashing, then transforms and inserts only rejected or otherwise missing rows. A changed file has a different SHA-256 hash and is intentionally treated as a new import.
- A new file must keep the same size and modification timestamp for two consecutive one-second checks before it is opened.
- Local AI concurrency is independently limited to one request by default.

Retries are deliberately limited to failures classified as transient or recoverable by Spring JDBC, such as a temporary connection loss. Invalid SQL, transformation defects, and other programming errors are not repeatedly hidden; they fail the file and invoke normal quarantine handling. A permanently unreadable source cannot be skipped ahead because later rows cannot be read, so after the configured I/O retries the file moves to `error/` with a failed manifest.

Excel's own format limits still apply: `.xlsx` supports at most 1,048,576 rows per sheet and `.xls` supports at most 65,536 rows per sheet. Datasets exceeding those limits should therefore use CSV/TSV or be split across independently imported files. Schema Serpent uses the first worksheet selected during preview, and that worksheet must contain a usable header and data rows, matching its original single-scenario-per-file behavior.

## File lifecycle and audit logs

An import first creates a `PROCESSING` database row and filesystem manifest. Both are finalized with the same row counters and outcome:

| Status | Meaning | Source destination |
|---|---|---|
| `COMPLETED` | No rejected rows | `archive/` |
| `PARTIAL` | Valid rows inserted, invalid rows rejected | `archive/` |
| `FAILED` | File or scenario could not be processed | `error/` |

Archived and failed files receive a collision-resistant name:

```text
<sanitized-original-name>-<UTC timestamp>-<8-char UUID>-<original-name>
```

Example:

```text
pharmacy_vendor_prices.xlsx-20260715-001530-123-a1b2c3d4-pharmacy_vendor_prices.xlsx
```

Manifest example:

```json
{
  "importId": "5e5e2ab8-f9d2-4f81-a7fc-6a3e7913e341",
  "fileName": "pharmacy_vendor_prices.xlsx",
  "sourceFileHash": "95b72e7e...",
  "status": "COMPLETED",
  "startedAt": "2026-07-14T21:23:08.379846Z",
  "completedAt": "2026-07-14T21:23:48.013004Z",
  "durationMs": 39633,
  "totalRows": 1000,
  "insertedRows": 1000,
  "duplicateRows": 0,
  "rejectedRows": 0,
  "skippedRows": 0,
  "errorType": null,
  "errorMessage": null
}
```

Rejected rows are written to a matching `.jsonl` file:

```json
{"sourceRowNumber":125,"errors":["currency must be a three-letter uppercase code"],"warnings":[]}
```

Complete exception stack traces remain in the application log; manifests contain a bounded exception type and message.
The database import row additionally stores the generated scenario once, file format and size, finish timestamp,
duration in milliseconds, and final archive/error filename. Detailed rejected rows stay in JSONL while
`vendor_price_import.rejected_rows` provides the reportable count.

## MCP server

Schema Serpent exposes a Streamable HTTP MCP endpoint:

```text
http://localhost:8080/mcp
```

Registered tools:

| Tool | Purpose |
|---|---|
| `vendor_price_report` | Execute an allowlisted, parameterized vendor-price report |
| `vendor_price_imports` | List import executions by status, date interval, rejection presence, and page |
| `vendor_price_import_details` | Return one import's lifecycle, counters, failure data, and generated scenario |
| `convert_currency` | Convert an amount between TCMB currencies using the latest applicable bulletin |
| `tcmb_exchange_rates` | List stored TCMB rates for an optional date |
| `tcmb_exchange_rate_report` | Compare stored currency-rate history with bounded metrics and grouping |
| `generate_vendor_price_report_request` | Convert a natural-language report request to report JSON |
| `explain_vendor_price_report` | Explain a report result in human-readable form |
| `generate_vendor_file_mapping_scenario` | Generate a transformation scenario from supplied sample JSON |
| `validate_vendor_file_mapping_scenario` | Review and optionally correct a proposed scenario |

### Test MCP from Bash

The included script initializes a Streamable HTTP MCP session, captures the `Mcp-Session-Id`, sends the initialized notification, calls `tools/list`, and prints all registered tool names.

Requirements:

```bash
brew install curl jq
```

Run it while Schema Serpent is running:

```bash
chmod +x test-mcp.sh
./test-mcp.sh
```

Override the URL or endpoint:

```bash
BASE_URL=http://localhost:8081 MCP_ENDPOINT=/mcp ./test-mcp.sh
```

## Import-execution MCP reporting

`vendor_price_imports` returns a zero-based paged list of import executions. Optional filters are `status`,
paired inclusive `dateFrom` and `dateTo` Istanbul calendar dates, and `hasRejectedRows`. Status is `PROCESSING`,
`COMPLETED`, `PARTIAL`, or `FAILED`; page size is limited to 100.

```json
{
  "status": "COMPLETED",
  "dateFrom": "2026-07-18",
  "dateTo": "2026-07-18",
  "hasRejectedRows": false,
  "page": 0,
  "size": 50
}
```

Each summary includes file metadata, start and finish timestamps, `durationMs`, all row counters, final error
information, and the archive/error filename. `vendor_price_import_details` accepts an import UUID returned by
the list tool and adds the complete transformation scenario.

Example prompts:

```text
List the files imported successfully today and show how long each one took.

Show today's partial imports with rejected-row counts.

Show today's failed imports with final error messages.

Which imports had rejected rows during the last seven days?

Show the complete import details and generated mapping scenario for import UUID <uuid>.
```

Use import-execution tools for file-processing outcomes. Use `vendor_price_report` for the normalized product
and price rows created by those imports.

## Vendor-price MCP reporting

The MCP tool does not accept SQL. It accepts a validated JSON request that supports:

- Full history or latest row per vendor/product
- Selected columns
- Nested `AND`/`OR` filters
- Date intervals
- `COUNT`, `COUNT_DISTINCT`, `SUM`, `AVG`, `MIN`, and `MAX`
- Grouping and aggregate `HAVING` filters
- Sorting
- Zero-based server-side paging, up to 500 rows per page

Available report fields:

```text
id, importId, vendorName, vendorProductCode, productName, productDetails, category,
listPrice, salePrice, listPriceTry, salePriceTry, vatRate, currency, convertedCurrency,
exchangeRateDate, exchangeRateValue, sourceFileName, sourceFileHash,
sourceRowNumber, transformationScenario, importedAt
```

Example: average sale price by vendor for TRY products:

```json
{
  "rowMode": "ALL",
  "select": ["vendorName", "currency"],
  "metrics": [
    { "function": "AVG", "field": "salePrice", "alias": "averageSalePrice" }
  ],
  "groupBy": ["vendorName", "currency"],
  "where": {
    "field": "currency",
    "operator": "EQ",
    "value": "TRY"
  },
  "sort": [
    { "field": "averageSalePrice", "direction": "DESC" }
  ],
  "page": { "number": 0, "size": 50 }
}
```

`LATEST_PER_PRODUCT` selects the newest row for each `(vendorName, vendorProductCode)` using `imported_at` and `id`. Use `ALL` for price history and date-range analysis.

The monetary fields have different meanings:

- `listPrice` and `salePrice` are original vendor amounts. Filter or group by `currency` before aggregating them.
- `listPriceTry` and `salePriceTry` are stored TRY conversions and can be compared or aggregated across different original currencies.
- `currency=TRY` means the vendor originally supplied TRY prices.
- `convertedCurrency=TRY` identifies the unit of the converted fields and is true for every imported row.
- Asking for “TRY-priced products” should filter `currency`; asking for “prices converted to TRY” should use the TRY amount fields without filtering out foreign-currency products.

Example: compare average converted sale values by original currency and keep only groups averaging at least 1,000 TRY:

```json
{
  "rowMode": "ALL",
  "select": ["currency", "convertedCurrency"],
  "metrics": [
    { "function": "AVG", "field": "salePriceTry", "alias": "averageSalePriceTry" }
  ],
  "groupBy": ["currency", "convertedCurrency"],
  "having": {
    "field": "averageSalePriceTry",
    "operator": "GTE",
    "value": 1000
  },
  "sort": [
    { "field": "averageSalePriceTry", "direction": "DESC" }
  ],
  "page": { "number": 0, "size": 50 }
}
```

## Currency conversion and limited reporting

`convert_currency` converts one non-negative amount between two currencies for an optional requested date. When no date is supplied, it uses today in `Europe/Istanbul`. The service selects the latest stored bulletin on or before that date. Foreign-to-foreign conversion uses TRY as the bridge:

```text
source normalized TRY rate = source quoted rate / source Unit
target normalized TRY rate = target quoted rate / target Unit
result = amount × source normalized TRY rate ÷ target normalized TRY rate
```

The result is rounded to four decimal places and includes the requested date, actual effective bulletin date, both normalized TRY rates, and the `TCMB_FOREX_SELLING` rate type. “Latest” means the latest stored TCMB indicative bulletin applicable to the requested date—not a live market quote.

`tcmb_exchange_rates` lists the complete stored bulletin applicable to an optional date. It returns the quoted unit, ForexBuying, ForexSelling, normalized ForexSelling rate per single unit, bulletin number, requested date, and effective bulletin date. A currency such as XDR may appear with no normalized selling rate when TCMB did not publish `ForexSelling`; listing the bulletin still succeeds.

`tcmb_exchange_rate_report` performs a deliberately bounded historical comparison. It reads fixed, parameterized rows from `tcmb_exchange_rate`; aggregation and cross-rate calculations execute in Java. The tool neither accepts SQL nor asks an LLM to calculate rates.

Currency tool examples:

```text
Convert 10 USD to TRY using the latest stored applicable TCMB rate.
Convert 100 EUR to GBP using the stored TCMB bulletin applicable on 2026-07-17.
List the TCMB exchange rates applicable today.
Compare USD and EUR against TRY by month and show first, last, average, and percentage change.
```

The historical currency report accepts at most 10 distinct currencies and an inclusive date range of at most
366 days. It supports `FOREX_BUYING` or `FOREX_SELLING`, grouping by `DAILY`, `WEEKLY`, `MONTHLY`, or `PERIOD`,
and the metrics `FIRST`, `LAST`, `MIN`, `MAX`, `AVG`, and `PERCENT_CHANGE`.

```json
{
  "currencies": ["USD", "EUR"],
  "comparisonCurrency": "TRY",
  "dateFrom": "2026-07-01",
  "dateTo": "2026-07-31",
  "rateField": "FOREX_SELLING",
  "granularity": "WEEKLY",
  "metrics": ["FIRST", "LAST", "AVG", "PERCENT_CHANGE"]
}
```

Each reported value means how many units of `comparisonCurrency` equal one unit of the row currency. A cross rate is calculated only when both currencies have the selected rate field for the same bulletin date. `PERCENT_CHANGE` compares the first and last available observations inside each output period. Weekends, holidays, unpublished fields, and dates absent from the local database do not create synthetic observations.

Historical reports use only bulletins already stored in PostgreSQL. They do not download or backfill missing historical dates. Therefore a July report is empty or partial if the application did not store those July bulletins.

Metric and grouping semantics:

- `FIRST` and `LAST` use the earliest and latest available bulletin observation in each output period.
- `MIN` and `MAX` use available same-date cross-rate observations.
- `AVG` is the arithmetic mean of available bulletin observations; it is not volume weighted.
- `PERCENT_CHANGE` is `(LAST - FIRST) / FIRST × 100` and is rounded to four decimal places.
- `DAILY` produces at most one row per currency and bulletin date.
- `WEEKLY` uses calendar weeks beginning Monday.
- `MONTHLY` uses calendar months.
- `PERIOD` produces one summary row per currency for the entire requested interval.

Simple MCP prompt examples:

```text
Convert 10 USD to TRY using the latest stored applicable TCMB bulletin.

List the TCMB rates applicable today and show the effective bulletin date.

Compare USD and EUR against TRY for the last 30 days. Group daily, return LAST values, and draw a line chart.

For July 2026, compare USD, EUR, and GBP against TRY. Return one summary per currency with FIRST, LAST, MIN, MAX, AVG, and PERCENT_CHANGE.
```

The first prompt should use `convert_currency`, the second `tcmb_exchange_rates`, and the comparison prompts `tcmb_exchange_rate_report`. The vendor-price report tool is not used for TCMB bulletin history.

## Claude Desktop as an MCP client

Register Schema Serpent as a machine-local MCP server in Claude Desktop. Schema Serpent itself runs locally over Streamable HTTP, so the Desktop configuration launches a local stdio-to-HTTP bridge using the experimental [`mcp-remote`](https://github.com/geelen/mcp-remote) package:

```text
Claude Desktop → stdio → mcp-remote → http://localhost:8080/mcp
```

### 1. Confirm the endpoint

Start Schema Serpent and verify:

```bash
./test-mcp.sh
```

### 2. Find `npx`

```bash
which npx
```

Using the absolute path avoids GUI applications receiving a different shell `PATH`.

### 3. Open Claude Desktop configuration

In Claude Desktop, open **Settings → Developer → Edit Config**. The usual paths are:

```text
macOS:   ~/Library/Application Support/Claude/claude_desktop_config.json
Windows: %APPDATA%\Claude\claude_desktop_config.json
```

Add Schema Serpent without removing existing servers:

```json
{
  "mcpServers": {
    "schema-serpent": {
      "command": "/absolute/path/from/which/npx",
      "args": [
        "-y",
        "mcp-remote",
        "http://localhost:8080/mcp",
        "--transport",
        "http-only"
      ]
    }
  }
}
```

If `npx` is directly available to Claude Desktop, `"command": "npx"` is sufficient.

### 4. Restart Claude Desktop and enable the local server

Fully quit and reopen Claude Desktop. Open a conversation, click the **+** button, choose **Connectors**, and enable `schema-serpent`. Check Developer settings if the local server does not connect. Anthropic's local MCP guidance describes the Connectors menu and Developer logs: [Getting Started with Local MCP Servers on Claude Desktop](https://support.claude.com/en/articles/10949351-getting-started-with-local-mcp-servers-on-claude-desktop).

Example questions:

```text
Show the latest TRY prices for Vitamin C products.

Compare average sale price by vendor and currency.

Show the price history for product code VIT-000001.

Which categories have the highest average sale price? Keep currencies separate.

How many rows were imported from each source file?
```

### Small reporting prompt examples

These short prompts are useful for testing the reporting tool without requesting a large result set:

```text
Show each vendor with its average sale price and product count. Return only 10 rows.

Group products by currency and show product count and average list price. Return 10 rows.

Show the 10 products with the highest sale price, including vendor name, product name, currency, and sale price.

Show the latest 10 products from Solgar with product code, product name, list price, sale price, and currency.

Show 10 products where sale price is lower than list price. Sort by sale price descending.

Group products by VAT rate and show the product count and average sale price. Return 10 rows.

Show the price history of vendor product code SOL-C-1000, including import date, list price, sale price, and currency. Sort newest first.

Show the latest price for each product. Include vendor, product code, product name, sale price, currency, and import date. Return 10 rows.

Show 10 TRY-priced products with vendor name, product name, and sale price. Sort cheapest first.

Use the Schema Serpent reporting tool to return five vendor names and product names. Do not provide a long explanation.
```

Claude should choose `vendor_price_report`, construct the structured request, and summarize the paged result. This setup is local to the current computer and Claude Desktop installation.

### Claude Desktop reporting examples

The following screenshots show Claude Desktop using Schema Serpent as a local MCP server, converting natural-language requests into MCP tool calls and rendering price reports, import history, and currency results.

#### 1. Average list price compared with average sale price

![Claude Desktop grouped bar chart comparing average list and sale prices by vendor](screencaptures/Screenshot%202026-07-15%20at%2001.29.37.png)

#### 2. Imported records grouped by currency

![Claude Desktop pie chart showing imported price records by currency](screencaptures/Screenshot%202026-07-15%20at%2001.31.26.png)

#### 3. Compact vendor-price dashboard

![Claude Desktop dashboard showing product and vendor totals, vendor ranking, currency distribution, and expensive products](screencaptures/Screenshot%202026-07-15%20at%2001.33.18.png)

#### 4. TRY vendor analytics dashboard

![Claude Desktop dashboard showing TRY vendor totals and vendors ranked by average sale price](screencaptures/Screenshot%202026-07-15%20at%2001.35.48.png)

#### 5. TRY price comparison and product-share analysis

![Claude Desktop grouped bar and donut charts comparing TRY vendor prices and distinct product shares](screencaptures/Screenshot%202026-07-15%20at%2001.36.02.png)

#### 6. Successful imports and processing durations

![Claude Desktop listing successfully completed vendor-price imports with file formats, durations, and inserted-row counts](screencaptures/Screenshot%202026-07-18%20at%2013.20.34.png)

#### 7. Applicable TCMB exchange rates

![Claude Desktop listing the stored TCMB exchange-rate bulletin applicable on the requested day](screencaptures/Screenshot%202026-07-18%20at%2013.22.34.png)

#### 8. Cross-currency conversion using a stored TCMB bulletin

![Claude Desktop converting EUR to GBP using the stored TCMB bulletin applicable on the requested date](screencaptures/Screenshot%202026-07-18%20at%2013.24.19.png)

## Troubleshooting

### `Context size has been exceeded` from LM Studio

- Keep `max-concurrent-requests: 1`.
- Configure at least a 16K context window in LM Studio.
- Ensure enough memory is available for the selected GGUF quantization and KV cache.
- Reduce preview size only if necessary; complete file rows are never sent to the model.

### Source column name/index mismatch

The service reconciles exact header names with actual zero-based indexes. Correctable one-based-index or neighboring-name mistakes are logged as warnings; unresolvable or out-of-range references fail validation.

### Malformed scenario JSON

One automatic repair request is sent with the invalid response and Java parsing/validation error. If the repaired response is also invalid, the file is moved to `error/`.

### Partial import

A `PARTIAL` manifest means valid rows were committed and rejected rows were written to `rejected/`. Correct the transformation behavior and copy the original file again. Existing rows become duplicates and previously rejected rows can be inserted safely.

### Clean a local test run

Stop the application first, then preserve `.gitkeep` files while removing runtime artifacts:

```bash
find import archive error rejected logs/imports \
  -type f ! -name '.gitkeep' -delete
```

Optionally clear the database:

```sql
TRUNCATE TABLE
    schema_serpent.vendor_price,
    schema_serpent.vendor_price_import,
    schema_serpent.tcmb_exchange_rate;
```

Truncating `vendor_price` and `vendor_price_import` preserves accumulated TCMB history for another import test. Truncating all three tables creates a true first-run state, so the next import must fetch a bulletin successfully before inserting prices.

## Limitations

- This is a training project, not a production pharmacy system.
- Product and price data are synthetic.
- Medicine prices, inventory, purchasing, patient, prescription, and pharmacy identity data are out of scope.
- File identity, the complete scenario, and lifecycle metadata are normalized into `vendor_price_import`; price rows retain only their parent `import_id` and source row number.
- PostgreSQL stores only the rejected-row count. Detailed rejected-row errors and warnings remain in filesystem JSONL audit files.
- Formula cells in streaming Excel imports use the cached value stored by the application that created the workbook; Schema Serpent does not load the workbook model to recalculate formulas.
- Only the first Excel worksheet is imported, and it must contain a usable header and data rows. Additional worksheets require separate source files.
- Database chunks commit independently. Resume and rejected-only retry require the exact same file bytes because identity is based on the parent SHA-256 hash plus child source row number.
- Startup recovery assumes one active Schema Serpent service per database; multiple service instances could incorrectly finalize each other's `PROCESSING` imports.
- The MCP endpoint currently has no authentication and should remain local or be protected before deployment.
- TCMB rates are indicative daily bulletins rather than live tradable market prices.
- Historical conversion requires an applicable bulletin already stored on or before the requested date; it may use the preceding working-day bulletin.
- The application does not backfill TCMB history, interpolate missing dates, or manufacture weekend/holiday observations.

## License

Copyright © 2026 Emre Gülay.

Schema Serpent is source-available under the [PolyForm Noncommercial License 1.0.0](LICENSE). Permitted noncommercial use is governed by that license. Commercial use, commercial distribution, resale, or offering the software as part of a paid service requires a separate written license from the copyright holder.

Contact the repository owner to discuss commercial licensing. The Maven project metadata contains the repository and developer information.
