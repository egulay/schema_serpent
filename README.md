> [!WARNING]
> 🇹🇷 **Önemli Not**
>
> Bu proje eğitim amacıyla paylaşılmıştır.
>
> İçerisinde bilinçli olarak bırakılmış mantıksal ve mimari eksiklikler vardır.
>
> Doğrudan kopyalanıp ticari ürün olarak sunulması tavsiye edilmez. Böyle bir tercihin en büyük maliyeti teknik borç değil, ticari itibardır.

# Schema Serpent

Schema Serpent is a Java 17/Spring Boot training project that imports inconsistent vendor price lists into one PostgreSQL table. It uses an LLM to infer a deterministic transformation scenario from a small file preview, executes that scenario in Java, and exposes the normalized price history through a read-only Model Context Protocol (MCP) reporting tool.

The domain is an imaginary pharmacy retailer. The sample catalog contains products a pharmacy might sell without including prescription or over-the-counter medicine prices: vitamins, supplements, dermocosmetics, oral care, baby care, first-aid supplies, orthopedic products, personal-care products, and devices such as thermometers, nebulizers, pulse oximeters, and blood-pressure monitors.

The project is intentionally designed to demonstrate a difficult integration problem:

> Different vendors describe the same business data using different column names, positions, units, decimal formats, currencies, abbreviations, and file formats.

Schema Serpent asks an LLM to describe the mapping, but the LLM does **not** transform every source row. Java validates the proposed scenario and executes the transformations locally, which keeps imports deterministic, auditable, and inexpensive.

## Main features

- Watches one import directory continuously.
- Supports `.csv`, `.tsv`, `.xls`, and `.xlsx` files.
- Waits for a new file to become stable before opening it.
- Extracts headers and up to 20 representative rows as an LLM preview.
- Generates a reusable JSON transformation scenario once per file.
- Validates, canonicalizes, dry-runs, and, when necessary, repairs the scenario before importing.
- Transforms complete files in Java and inserts valid rows in configurable chunks.
- Processes up to eight files concurrently while limiting local LLM requests to one at a time.
- Prevents duplicate source rows using the SHA-256 file hash and source row number.
- Preserves price history: a product may appear in files imported on different dates.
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
| PostgreSQL | Normalized vendor price history |
| Spring JDBC | Parameterized dynamic reports and batch inserts |
| Spring Data JPA/Hibernate | Entity mapping and schema validation |
| Apache POI | XLS and XLSX reading |
| Apache Commons CSV | CSV and TSV parsing |
| Jackson | Scenario, MCP, manifest, and JSONB serialization |
| Lombok | Boilerplate reduction and immutable local variables with `val` |
| Maven | Build and dependency management |

## Processing flow

```mermaid
flowchart TD
    A["Vendor drops CSV, TSV, XLS, or XLSX"] --> B["Filesystem listener waits for stable size and timestamp"]
    B --> C["Read headers and preview rows"]
    C --> D["Send preview and target contract to configured LLM"]
    D --> E["Receive TransformationScenario JSON"]
    E --> F["Canonicalize source columns and validate scenario"]
    F --> G["Dry-run scenario against preview"]
    G -->|"invalid JSON or semantics"| H["One LLM repair attempt"]
    H --> F
    G -->|"valid"| I["Read complete file in bounded chunks"]
    I --> J["Transform and validate rows in Java"]
    J --> K["Batch insert accepted rows into PostgreSQL"]
    J --> L["Write rejected rows as JSONL"]
    K --> M["Write COMPLETED or PARTIAL manifest"]
    M --> N["Move source file to archive"]
    F -->|"unrecoverable failure"| O["Write FAILED manifest and move file to error"]
    K --> P["MCP reporting over normalized price history"]
```

The LLM is called for scenario generation, not once per row. A 1,000-row file therefore still requires only one accepted scenario, plus at most one parsing repair and one semantic repair when needed.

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

After a clean import, the target table contains 4,000 rows:

```sql
SELECT source_file_name, COUNT(*)
FROM schema_serpent.vendor_price
GROUP BY source_file_name
ORDER BY source_file_name;
```

Running the same four files again tests idempotency. The database count remains 4,000 because identical source rows conflict on `(source_file_hash, source_row_number)` and are counted as duplicates rather than inserted again.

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

The exact scenario is generated for each file and stored in the `transformation_scenario` JSONB column on every imported row for training and auditing purposes.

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

All source layouts converge on `schema_serpent.vendor_price`:

| Column | Type | Meaning |
|---|---|---|
| `id` | UUID | Database row identifier |
| `vendor_name` | VARCHAR(255) | Brand, maker, supplier, or vendor |
| `vendor_product_code` | VARCHAR(255) | Vendor-specific product code |
| `product_name` | VARCHAR(500) | Normalized product name |
| `product_details` | VARCHAR(2000) | Pack, size, strength, color, or short description |
| `category` | VARCHAR(255) | Product category |
| `list_price` | NUMERIC(19,4) | Non-negative list price |
| `sale_price` | NUMERIC(19,4) | Non-negative sale price, already including VAT |
| `vat_rate` | NUMERIC(5,2) | VAT percentage from 0 through 100 |
| `currency` | VARCHAR(3) | Uppercase ISO-style currency code |
| `source_file_name` | VARCHAR(1024) | Original source filename |
| `source_file_hash` | VARCHAR(64) | Lowercase SHA-256 hash |
| `source_row_number` | INTEGER | Original one-based source row number |
| `transformation_scenario` | JSONB | Complete scenario used for the row |
| `imported_at` | TIMESTAMPTZ | Database-generated import timestamp |

`(source_file_hash, source_row_number)` is unique. Reimporting an unchanged file is safe and supports recovery from a partial import.

## Chunking and concurrency

Default ingestion configuration:

```yaml
parallelism: 8
queue-capacity: 256
chunk-size: 500
stability-check-interval: 1s
required-stable-checks: 2
```

- At most eight files are processed concurrently.
- The bounded queue prevents unlimited pending-file growth.
- Each database chunk contains at most 500 accepted models.
- Batch inserts use `ON CONFLICT DO NOTHING` for idempotency.
- A new file must keep the same size and modification timestamp for two consecutive one-second checks before it is opened.
- Local AI concurrency is independently limited to one request by default.

## File lifecycle and audit logs

An import first creates a `PROCESSING` manifest. It finishes as:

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
  "fileName": "pharmacy_vendor_prices.xlsx",
  "sourceFileHash": "95b72e7e...",
  "status": "COMPLETED",
  "startedAt": "2026-07-14T21:23:08.379846Z",
  "completedAt": "2026-07-14T21:23:48.013004Z",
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

## MCP server

Schema Serpent exposes a Streamable HTTP MCP endpoint:

```text
http://localhost:8080/mcp
```

Registered tools:

| Tool | Purpose |
|---|---|
| `vendor_price_report` | Execute an allowlisted, parameterized vendor-price report |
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

## Flexible MCP reporting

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
id, vendorName, vendorProductCode, productName, productDetails, category,
listPrice, salePrice, vatRate, currency, sourceFileName, sourceFileHash,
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

Do not aggregate monetary values across currencies unless currency is filtered or included in the grouping.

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

The following screenshots show Claude Desktop using Schema Serpent as a local MCP server, converting natural-language reporting requests into structured queries and rendering the returned data as charts and dashboards.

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
TRUNCATE TABLE schema_serpent.vendor_price;
```

## Limitations

- This is a training project, not a production pharmacy system.
- Product and price data are synthetic.
- Medicine prices, inventory, purchasing, patient, prescription, and pharmacy identity data are out of scope.
- The complete scenario is duplicated in every imported row for audit visibility; a production system would likely normalize import executions into a separate table.
- XLSX processing is chunked after reading, but Apache POI's workbook model can still hold a large workbook in memory.
- Database chunks commit independently; idempotency supports retry after a partial import.
- The MCP endpoint currently has no authentication and should remain local or be protected before deployment.
- Currency conversion is not implemented; reports must keep currencies separate.

## License

MIT License. See the Maven project metadata for repository and developer information.
