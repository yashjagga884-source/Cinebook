# CineBook Milestone Progress

## Phase 1 — 2026-11-25 (Historical Baseline)

- Completed initial prototype, CSV booking persistence, and dated verification captures under `docs/evidence/`.
- Commit `bbeda39` consolidated the application under `src/` with customer registration/login persistence (`data/customers.csv`).

## Phase 2 & MySQL 8.0 JDBC — 2026-12-12

### Implemented

- **MySQL 8.0 JDBC Layer (`src/jdbc/`, `sql/schema.sql`, `lib/mysql-connector-j-8.4.0.jar`):**
  - Downloaded and SHA-1 verified `mysql-connector-j-8.4.0.jar` from Maven Central.
  - Added `sql/schema.sql` and `SchemaInitializer` for `users`, `cinemas`, `screens`, `movies`, `shows`, `bookings`, and `booking_seats` (`uq_active_show_seat`).
  - Implemented `DatabaseConfig`, `JdbcConnectionManager`, `JdbcUserRepository`, `JdbcCatalogRepository`, and transactional `JdbcBookingRepository`.
- **Automatic CSV Fallback & Shared Persistence Layer (`src/repository/`, `src/util/`):**
  - Added `UserRepository`, `CatalogRepository`, and `BookingRepository` interfaces with `StorageManager` routing `auto` -> MySQL JDBC with automatic fallback to `FileCustomerRepository`, `FileCatalogRepository`, and `FileBookingRepository`.
  - Extracted shared `CsvUtil`, `PasswordUtil` (PBKDF2-HMAC-SHA256 with legacy compatibility), and `ValidationUtil`.
- **Phase 2 Features (`src/model/`, `src/manager/`, `src/ui/`, `src/Main.java`):**
  - Added `Admin` role, `AdminMenuHandler`, and `CatalogManager` (CRUD for movies, cinemas, screens, and shows with referential-integrity guards).
  - Implemented startup booking restoration (`BookingManager.restoreBookings`) and persisted cancellations (`BookingManager.cancel` / `cancelById`).
  - Added `ReportService` (Stream analytics by movie, show occupancy, and totals) and `CsvImportExportService` (export bookings/movies/reports, import `.csv`/`.dat` movies, migrate CSV users/bookings).
  - Added temporary seat holds (`SeatHold`, `SeatHoldRepository`, `JdbcSeatHoldRepository`, `FileSeatHoldRepository`, `SeatHoldManager`) with `ScheduledExecutorService` background expiry cleanup, `H` seat map indicators, customer hold confirm/release (`Option 7`), and admin hold cleanup (`Option 11`).
  - Added snacks & concessions add-ons (`SnackItem`, `BookingAddon`, `SnackRepository`, `JdbcSnackRepository`, `FileSnackRepository`, `SnackManager`, `snacks` + `booking_addons` tables), optional snack checkout flow, ticket-vs-snack revenue analytics in `ReportService`, and Admin snack management (`Option 12`).
- **Verification & Documentation:**
  - Verified clean compilation (`javac --release 21 -Xlint:all`), all `11/11` automated tests (via `test/CineBookPhase2Test.java`, subsequently removed) including temporary seat holds, scheduled background expiry cleanup, snacks/add-ons persistence & revenue split, CSV fallback, and live MySQL 8.0 JDBC schema, transactions, constraints, startup restore, cancellation, and rebooking.
