# CineBook

A Java (`JDK 21+`) console cinema ticket booking application with **MySQL 8.0 JDBC** primary persistence, automatic **UTF-8 CSV fallback**, **Admin** catalogue/show management, **Java Stream** analytics reports, and **CSV import/export**.

## Overview

CineBook prevents double-booking at both application and database levels:
- **MySQL 8.0 JDBC Persistence (`src/jdbc/`)**: Stores `users`, `cinemas`, `screens`, `movies`, `shows`, `bookings`, `booking_seats`, `booking_addons`, `snacks`, and `seat_holds` using `PreparedStatement`, explicit JDBC transactions (`setAutoCommit(false)` / `commit()` / `rollback()`), and uniqueness constraints (`uq_active_show_seat`, `uq_held_show_seat`) to prevent double-booking or conflicting holds while permitting rebooking after cancellation/expiry.
- **Automatic CSV Fallback (`src/util/`)**: If MySQL is unreachable or unconfigured (and `storage.mode=auto`), `StorageManager` automatically falls back to UTF-8 CSV files (`data/bookings.csv`, `data/customers.csv`, `data/movies.csv`, `data/cinemas.csv`, `data/screens.csv`, `data/shows.csv`, `data/seat_holds.csv`, `data/snacks.csv`) using atomic temp-file replacement.
- **Snacks & Concessions Add-Ons**: Customers can browse snacks (`SNK001`–`SNK005`) and attach quantities (e.g. `SNK001:2,SNK003`) during checkout; Admin can add, update, disable, or delete snacks, and `ReportService` splits ticket vs. snack revenue.
- **Temporary Seat Hold + Expiry Cleanup**: Seats selected during booking are temporarily locked (`H`) for a configurable TTL (`CINEBOOK_HOLD_SECONDS`, default `120`s). A background `ScheduledExecutorService` daemon thread (`CINEBOOK_HOLD_CLEANUP_SECONDS`, default `5`s) automatically expires and releases abandoned holds across memory, MySQL, and CSV.
- **Startup Restoration & Cancellation Persistence**: Restores saved bookings, occupied seats, and unexpired holds on startup, verifies every saved booking by reloading from storage, and persists cancellations before releasing seats.
- **Admin & Customer Roles**: Supports customer registration/login, movie search, seat map display, booking/cancellation, plus an Admin menu for movie/cinema/screen/show CRUD, all-booking management, Stream analytics, and CSV import/export/migration.

## Project Structure

```text
Cinebook/
├── config/
│   └── db.properties.example        # Template for MySQL JDBC configuration
├── data/                            # CSV fallback & sample seed data
├── lib/
│   └── mysql-connector-j-8.4.0.jar  # MySQL 8.0 Connector/J JDBC driver
├── sql/
│   └── schema.sql                   # Idempotent MySQL 8.0 DDL schema
├── src/
│   ├── Main.java                    # Console entrypoint
│   ├── jdbc/                        # DatabaseConfig, JdbcConnectionManager, SchemaInitializer, Jdbc*Repository
│   ├── manager/                     # StorageManager, AuthManager, CatalogManager, BookingManager, SeatHoldManager, SnackManager, ReportService, CsvImportExportService
│   ├── model/                       # User, Customer, Admin, Movie, Cinema, Screen, Show, Seat, SeatType, SeatHold, SnackItem, BookingAddon, Booking
│   ├── repository/                  # BookingRepository, CatalogRepository, UserRepository, SeatHoldRepository, SnackRepository, PersistedBooking, PersistedSeat, PersistedAddon
│   ├── ui/                          # ConsolePrinter, AdminMenuHandler
│   └── util/                        # CsvUtil, PasswordUtil, ValidationUtil, File*Repository
├── test/
│   └── CineBookPhase2Test.java      # Automated verification suite
└── docs/                            # Scope, design, concept map, validation, and progress logs
```

## Prerequisites

- **Java Development Kit (JDK) 21 LTS or later**
- **MySQL Server 8.0** (optional at runtime — falls back automatically to CSV in `auto` mode)
- **MySQL Connector/J** (`lib/mysql-connector-j-8.4.0.jar`, included)

## MySQL JDBC Configuration

By default (`storage.mode=auto`), CineBook attempts to connect to `jdbc:mysql://localhost:3306/cinebook?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC` using `config/db.properties` and/or environment variables:

1. Copy `config/db.properties.example` to `config/db.properties` (gitignored) and fill in `db.user` / `db.password`, **or**
2. Set environment variables:
   - `CINEBOOK_DB_URL`
   - `CINEBOOK_DB_USER`
   - `CINEBOOK_DB_PASSWORD`
   - `CINEBOOK_STORAGE_MODE` (`auto`, `jdbc`, or `csv`)
3. Optionally pre-create the schema manually with `mysql -u root -p < sql/schema.sql` (otherwise `SchemaInitializer` runs idempotent `CREATE TABLE IF NOT EXISTS` statements automatically on connection).

### Default Admin Account

When no admin exists in storage, `AuthManager` seeds an admin account using `CINEBOOK_ADMIN_EMAIL` (default `admin@cinebook.com`) and `CINEBOOK_ADMIN_PASSWORD` (default `admin123`), stored hashed with PBKDF2-HMAC-SHA256.

## Compile, Run & Test (PowerShell)

- **Compile & Run:**
  ```powershell
  $sources = Get-ChildItem -Path src -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
  javac --release 21 -Xlint:all -cp "lib\mysql-connector-j-8.4.0.jar" -d out $sources
  if ($?) { java -cp "out;lib\mysql-connector-j-8.4.0.jar" Main }
  ```

- **Run Automated Tests (CSV + Fallback + Optional Live MySQL):**
  ```powershell
  javac --release 21 -Xlint:all -cp "out;lib\mysql-connector-j-8.4.0.jar" -d out-test test\CineBookPhase2Test.java
  if ($?) { java -cp "out;out-test;lib\mysql-connector-j-8.4.0.jar" CineBookPhase2Test }
  ```
  To include the live MySQL JDBC integration test against a dedicated test schema:
  ```powershell
  $env:CINEBOOK_TEST_JDBC_URL="jdbc:mysql://localhost:3306/cinebook_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
  $env:CINEBOOK_TEST_JDBC_USER="root"
  $env:CINEBOOK_TEST_JDBC_PASSWORD="<your-password>"
  java -cp "out;out-test;lib\mysql-connector-j-8.4.0.jar" CineBookPhase2Test
  ```

## Documentation

- [Problem and Scope](docs/problem-and-scope.md)
- [Design and Architecture](docs/design.md)
- [Java Concept Map](docs/concept-map.md)
- [Validation Record](docs/validation.md)
- [Milestone Progress](docs/progress.md)
- [SQL Schema](sql/schema.sql)

## Contributors

- **Yash Jagga** ([@yashjagga884-source](https://github.com/yashjagga884-source))
- **Vaibhav** ([@Vaibhav-1512](https://github.com/Vaibhav-1512))
- **Hitesh** ([@Hitesh0425](https://github.com/Hitesh0425))
