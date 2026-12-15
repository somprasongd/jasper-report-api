# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses [Semantic Versioning](https://semver.org/).

Add entries under `## [Unreleased]` as you work; `make release` moves them into a dated version section.

## [Unreleased]

## [0.5.2] - 2026-12-15

### Changed
- JasperReports 7.1.1 (was 7.1.0) and Spring Boot 4.1.3 (was 4.1.2). 7.1.1 adds page backcolor for report templates; nothing that `POST /api/v1/reports/convert` reports on changed.

## [0.5.1] - 2026-12-15

### Changed
- JasperReports 7.1.0 (was 7.0.8): a DPI setting for report templates, and the PDF exporter is split into a new `jasperreports-pdf-core` module (PDF export still runs on the classic OpenPDF 1 producer).
- `POST /api/v1/reports/convert`: 24 of the class names it reported as "moved" no longer exist in JasperReports 7.1.0 (the classes of the PDF producer); the warnings now name the 7.1.0 classes.
- Spring Boot 4.1.2 (was 4.1.1), AWS SDK 2.60.4 (was 2.55.11).
- Build: Maven wrapper 3.10.2 (was 3.10.0); the Docker build stage uses `maven:3.10.0-eclipse-temurin-27` instead of `maven:3.9-eclipse-temurin-26`. The jar is still built for Java 21 and the image still runs on `eclipse-temurin:21-jre-noble`.

## [0.5.0] - 2026-12-15

### Added
- `report.limits.max-spreadsheet-pages` (default 5000): the page limit of xlsx and csv for reports with `ignorePagination="true"`, counted in pages of the report's own height.
- `report.limits.max-elements-per-page` (default 10000) and the error code 422 `PAGE_TOO_FULL`; see Changed.
- `0` switches off `max-pages`, `max-spreadsheet-pages` and `max-elements-per-page`.
- `POST /api/v1/reports/validate` warns about files that set a property which belongs to the server's limits.

### Changed
- **PostgreSQL datasources with `read-only: true` (the default) really refuse writes.** Each render runs in one read-only transaction that is rolled back at the end. A report whose query inserts, calls `nextval()` or a function that runs `CREATE TEMP TABLE` now answers 502 `DATABASE_ERROR`; give it a datasource with `read-only: false`. If the database sets `idle_in_transaction_session_timeout`, keep it longer than `report.limits.fill-timeout`.
- **A JRXML that sets `net.sf.jasperreports.governor.*` or `net.sf.jasperreports.jdbc.query.timeout`** (as a property or a property expression) is refused with 422 `REPORT_COMPILE_FAILED`: it replaced the server's `report.limits.*`. Remove it from the report.
- **Reports with `ignorePagination="true"` have a page limit**: `max-pages` for pdf, `max-spreadsheet-pages` for xlsx and csv. Raise them if a long export now answers 422 `PAGE_LIMIT_EXCEEDED`. Not covered: the parts of a report book, and xlsx/csv of a report with a sub-report or with group footers at the bottom of the page, which go on to a second long page instead. A pdf also starts a new page at 14,400pt (200 inches), the largest page PDF readers open, with the page and column headers and footers repeated.
- **A page may hold 10,000 texts, lines and images per A4 of its area** (`max-elements-per-page`; times `max-spreadsheet-pages` in a report book); more answers 422 `PAGE_TOO_FULL`. It stops reports whose rows have no height and therefore never start a new page.

### Fixed
- `report.limits.max-pages` had no effect on reports with `ignorePagination="true"`.
- `read-only: true` did not stop a report from writing to PostgreSQL.
- A session setting changed by one report stayed on the pooled PostgreSQL connection for the next one. With `read-only: true` every setting is undone; with `read-only: false` only `statement_timeout` is set again.
- A sub-report loaded through `SUBREPORT_DIR` that does not compile answers with its own error (422 `REPORT_COMPILE_FAILED`) instead of 500 "Resource not found".

## [0.4.0] - 2026-10-07

### Added
- `disposition` in render requests (`inline` or `attachment`, case-insensitive) chooses whether `Content-Disposition` asks the browser to show or to download the document. Without it nothing changes: pdf is `inline`, xlsx and csv are `attachment`. `Content-Type` still follows `format`. Any other value answers 400 `DISPOSITION_INVALID`.

## [0.3.0] - 2026-10-07

### Added
- `report.sources.http.allowed-hosts` (`HTTP_ALLOWED_HOSTS`) accepts `host:port` (only that port; a URL without a port means 80/443) and `*.domain` wildcards (every sub-domain at any depth, not the domain itself), for example `*.reports.svc.cluster.local`. A plain `host` still allows every port. A malformed entry now stops the API at startup.
- CI workflow: tests and a Docker image build on every push to `main` and every pull request.
- Dependabot: weekly update PRs for Maven dependencies, the Docker base images and GitHub Actions.
- `format: "xlsx"` and `format: "csv"` in render requests (they used to answer 400 `FORMAT_UNSUPPORTED`). Spreadsheets and CSV are sent as attachments; CSV is UTF-8 with a byte order mark so Excel reads Thai (`report.export.csv-bom: false` turns it off). Any other `format` is still refused. `.xls`, `docx` and `html` are not supported.
- Swap-file virtualizer for every render: only `report.virtualizer.max-pages-in-memory` (default 100) pages of a report stay on the heap while it is filled, the rest go to a temporary file under `report.cache.work-dir/swap` that is deleted when the render ends. `report.virtualizer.enabled: false` turns it off; if the swap file cannot be created the render goes on without it.
- OpenAPI 3.1 contract at `GET /api/v1/openapi.yaml` (no API key needed), written by hand in `src/main/resources/openapi/openapi.yaml` and checked against the code by `OpenApiContractTest` (routes, request fields, formats, error codes).
- `POST /api/v1/reports/convert` converts a JasperReports 6.x JRXML (including the DOCTYPE-era syntax) to the JR 7 syntax so reports can be migrated without opening each one in Jaspersoft Studio 7; `scripts/jrxml-upgrade.sh` calls it for a file and `scripts/jrxml-migrate-check.sh` converts, validates and renders a whole folder and compares the PDFs with the old system's (page count, text, page images). Constructs without a faithful JR 7 equivalent (charts, maps, barbecue, moved JasperReports classes, `reportFont` sizes, ...) are listed in `warnings` with their location instead of being dropped. `reportFont` sizes are kept in the converted style (JR 6 ignored them and printed 10pt; each one is warned about), and properties JR 6.21.5 knows but JR 7.0.8 does not (map component, SWF exporter, query executers of dropped languages, ...) are kept with a warning. New error codes `CONVERT_FAILED` and `JRXML_TOO_LARGE`.
- Tests: sub-reports fed from a nested array of the request `data` (`JsonDataSource.subDataSource`).

### Changed
- `SOURCE_NOT_ALLOWED` for a host outside the allowlist names the host with its port (`host 'files.internal:443' ...`).

### Fixed
- A report that JR 7 refuses to load with an unchecked exception (for example a `plsql` query, which has no executer in JR 7) is answered with 422 `REPORT_COMPILE_FAILED` instead of 500 `INTERNAL_ERROR`.

## [0.2.0] - 2026-10-06

### Added
- Render without a database: `datasource: "none"` (or no datasource at all for a report that has no `<query>`) fills with one empty record, so blank forms and parameter-only reports need no tenant or DB.
- `data` field in render and validate requests: JSON read by a report's `<query language="json">` instead of a database. Limited by `report.limits.max-data-size` (default 10MB); not logged. New error codes `DATA_AND_DATASOURCE`, `DATA_NOT_SUPPORTED`, `DATA_TOO_LARGE` and `DATASOURCE_NONE_NOT_ALLOWED`.
- `jasperreports-json` dependency.
- MariaDB (also usable for MySQL, with a `jdbc:mariadb://` URL) and SQL Server JDBC drivers on the class path (about 2.3 MB more in the jar); a datasource only needs its URL. Oracle is not bundled: its licence (FUTC) is not open source and requires shipping a copy of the licence; the README shows how to add it.
- README: how to add or remove JDBC drivers in `pom.xml` and the licences of the third-party components.
- Apache License 2.0 (`LICENSE`, `NOTICE`) for the project itself.
- `report.limits.query-timeout` now applies to every JDBC driver through `Statement.setQueryTimeout` (it used to be PostgreSQL only) and a query over the limit answers 504 `QUERY_TIMEOUT`.

### Changed
- `JSON_INPUT_STREAM` and `JSON_SOURCE` report parameters can no longer be set by a client.
- Release workflow actions upgraded to their Node 24 versions.

## [0.1.0] - 2026-10-06

First release.

### Added
- `POST /api/v1/reports/render` renders a JRXML report to PDF (JasperReports 7.0.8); `POST /api/v1/jasper/generate` stays compatible with the `jasperreports-pdf` request shape.
- `POST /api/v1/reports/validate` compiles a report and warns about risky constructs such as `$P!{...}` in SQL.
- Report sources: a mounted folder, S3-compatible storage (rustfs, MinIO, AWS S3) restricted to allow-listed buckets, and http(s) restricted to allow-listed hosts. Pre-signed URLs work for private buckets.
- Report folders ("bundles") with sub-reports, images and message bundles on every source, plus parallel downloads for http(s).
- Stale-if-error for S3 and http(s): the last good copy is served while the storage is down, but never for not-found, forbidden or expired pre-signed URLs.
- Per-request language (`i18n`) through message bundles stored next to the JRXML.
- Logical datasource names per tenant; JDBC URLs and passwords stay on the server.
- Embedded Thai font (TH Sarabun New), barcodes and QR codes, including Thai text.
- API keys, limits on concurrent renders, render time and page count, Prometheus metrics, health and readiness endpoints, RFC 9457 error responses.
- Docker image and a one-command demo (`make dev-up`) with PostgreSQL sample data and rustfs.
- Release workflow: a `v*` tag builds the jar, publishes the image to GHCR and creates a GitHub Release.

[Unreleased]: https://github.com/somprasongd/jasper-report-api/compare/v0.5.2...HEAD
[0.5.2]: https://github.com/somprasongd/jasper-report-api/compare/v0.5.1...v0.5.2
[0.5.1]: https://github.com/somprasongd/jasper-report-api/compare/v0.5.0...v0.5.1
[0.5.0]: https://github.com/somprasongd/jasper-report-api/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/somprasongd/jasper-report-api/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/somprasongd/jasper-report-api/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/somprasongd/jasper-report-api/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/somprasongd/jasper-report-api/releases/tag/v0.1.0
