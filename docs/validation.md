# CineBook Validation Record

## Phase 1 Baseline

Historical Phase 1 captures remain under `docs/evidence/`.

## Phase 2 & JDBC Validation (`2026-12-12`)

| Check | Scope | Observed Result | Notes |
|---|---|---|---|
| Full source compile (`--release 21 -Xlint:all`) | All `src/**/*.java` + `lib/mysql-connector-j-8.4.0.jar` | PASS (0 errors, 0 warnings) | Verified with JDK 26 `javac --release 21` |
| Test suite compile (`--release 21 -Xlint:all`) | `test/CineBookPhase2Test.java` | PASS (0 errors, 0 warnings) | Verified against `out/` and MySQL Connector/J |
| Password hashing & legacy auth | `PasswordUtil` | PASS | PBKDF2 hash/verify + legacy plaintext match |
| User CSV persistence & legacy load | `AuthManager` + `FileCustomerRepository` | PASS | Legacy 4-col rows load; Admin auto-seeded; duplicate email blocked |
| Catalog CRUD & referential guards | `CatalogManager` + `FileCatalogRepository` | PASS | Movie add/update/delete, show/screen/cinema CRUD, delete guards |
| Booking restore, cancel persistence & rebook | `BookingManager` + `FileBookingRepository` | PASS | Startup restore marks seats booked; cancel persists and releases seats |
| Stream analytics | `ReportService` | PASS | Excludes cancelled bookings from active counts and revenue |
| CSV import/export & sync | `CsvImportExportService` | PASS | `.dat` movie import, CSV exports, and CSV-to-storage migration |
| Storage fallback vs strict JDBC | `StorageManager` + `DatabaseConfig` | PASS | Unreachable MySQL falls back in `auto` mode and fails in `jdbc` mode |
| Temporary seat hold, lock isolation, confirm & release | `SeatHoldManager` + `FileSeatHoldRepository` | PASS | Held seats block competing holds/bookings; confirm creates booking; release restores availability |
| Seat hold background expiry cleanup & restart restore | `ScheduledExecutorService` + `SeatHoldManager` | PASS | Expired hold purged automatically by daemon thread; valid holds survive restart |
| Snacks CRUD, checkout add-ons, CSV restore & revenue split | `SnackManager` + `FileSnackRepository` + `ReportService` | PASS | Merged snack quantities, blocked unavailable/referenced snacks, split ticket vs snack revenue |
| CLI end-to-end smoke test (CSV) | `Main` with temp copy of `data/` | PASS (exit code 0) | Restored existing `CUS002` booking, booked `A1,A2`, ran Admin report/add/export |
| Live MySQL 8.0 JDBC integration test | `Jdbc*Repository` + `SchemaInitializer` on `cinebook_test` | PASS (`11 passed, 0 failed`) | Verified DDL (`seat_holds`, `snacks`, `booking_addons`), transactional booking, `uq_held_show_seat`, hold expiry cleanup, restore, cancel, and rebook |
| Live `Main` CLI with MySQL 8.0 | `Main` connected via `config/db.properties` (`cinebook`) | PASS (exit code 0) | Verified `MySQL JDBC -> jdbc:mysql://localhost:3306/cinebook`, snack checkout add-ons, Admin snack CRUD, and analytics split |

## Reproduction (PowerShell)

```powershell
$sources = Get-ChildItem -Path src -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
javac --release 21 -Xlint:all -cp "lib\mysql-connector-j-8.4.0.jar" -d out $sources
javac --release 21 -Xlint:all -cp "out;lib\mysql-connector-j-8.4.0.jar" -d out-test test\CineBookPhase2Test.java
java -cp "out;out-test;lib\mysql-connector-j-8.4.0.jar" CineBookPhase2Test
```
