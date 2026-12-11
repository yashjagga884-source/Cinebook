# CineBook Architecture & Phase 2 Design

## Package and Class Responsibilities

| Package | Classes | Responsibility |
|---|---|---|
| default | `Main` | Application startup, storage bootstrap, registration/login, customer menu |
| `model` | `User`, `Customer`, `Admin`, `Movie`, `Cinema`, `Screen`, `Show`, `Seat`, `SeatType`, `SeatHold`, `SnackItem`, `BookingAddon`, `Booking` | Domain entities, role hierarchy, seat layout creation, hold state, concessions, pricing tiers |
| `repository` | `BookingRepository`, `CatalogRepository`, `UserRepository`, `SeatHoldRepository`, `SnackRepository`, `PersistedBooking`, `PersistedSeat`, `PersistedAddon` | Storage-agnostic persistence contracts and immutable snapshots |
| `jdbc` | `DatabaseConfig`, `JdbcConnectionManager`, `SchemaInitializer`, `JdbcUserRepository`, `JdbcCatalogRepository`, `JdbcBookingRepository`, `JdbcSeatHoldRepository`, `JdbcSnackRepository` | MySQL 8.0 configuration, connections, idempotent DDL, transactional JDBC DAOs |
| `util` | `CsvUtil`, `PasswordUtil`, `ValidationUtil`, `FileBookingRepository`, `FileCustomerRepository`, `FileCatalogRepository`, `FileSeatHoldRepository`, `FileSnackRepository` | Shared CSV codec & atomic file writes, PBKDF2 password hashing, CSV fallback repos |
| `manager` | `StorageManager`, `AuthManager`, `CatalogManager`, `BookingManager`, `SeatHoldManager`, `SnackManager`, `ReportService`, `CsvImportExportService` | Storage mode routing, authentication, catalog & snack CRUD, booking transactions, timed hold expiry cleanup, Stream analytics, CSV import/export/sync |
| `ui` | `ConsolePrinter`, `AdminMenuHandler` | Console formatting and admin workflows |

## Storage Routing & Fallback Flow

```mermaid
flowchart TD
  A[Load DatabaseConfig] --> B{storage.mode}
  B -- csv --> F[CSV Fallback Repositories]
  B -- auto / jdbc --> C[Connect MySQL via DriverManager]
  C -- Success --> D[SchemaInitializer ensures DDL tables]
  D --> E[JdbcUser / JdbcCatalog / JdbcBooking Repositories]
  C -- SQLException & auto --> F
  C -- SQLException & jdbc --> G[Fail Startup Clearly]
```

## Relational Schema (`sql/schema.sql`)

```mermaid
erDiagram
  users ||--o{ bookings : places
  movies ||--o{ shows : schedules
  cinemas ||--o{ shows : hosts
  screens ||--o{ shows : uses
  shows ||--o{ bookings : receives
  bookings ||--|{ booking_seats : reserves
  bookings ||--o{ booking_addons : includes
  snacks ||--o{ booking_addons : referenced_by
  shows ||--o{ booking_seats : tracks
  users ||--o{ seat_holds : locks
  shows ||--o{ seat_holds : holds
```

### Active-Seat & Hold Uniqueness in MySQL

`booking_seats` stores `active_flag TINYINT NULL DEFAULT 1` with `UNIQUE KEY uq_active_show_seat (show_id, seat_number, active_flag)`:
- Booking seats inserts `active_flag = 1` inside a JDBC transaction (`setAutoCommit(false)`). Any conflicting active seat triggers a unique constraint violation and transaction rollback.
- Cancelling a booking runs inside a JDBC transaction: `bookings.cancelled = TRUE` and `booking_seats.active_flag = NULL`, preserving booking history while allowing future bookings to reserve the released seats (`UNIQUE` allows multiple `NULL`s).

`seat_holds` enforces `UNIQUE KEY uq_held_show_seat (show_id, seat_number)` and stores `expires_at_ms BIGINT`. `SeatHoldManager` uses a daemon `ScheduledExecutorService` to purge expired holds automatically from both memory and storage (`MySQL` or `data/seat_holds.csv`).

## Startup Restoration & Verification

1. `StorageManager` initializes either MySQL JDBC or CSV fallback repositories.
2. `AuthManager.loadUsers()` loads existing customers/admins (supporting legacy 4-column `data/customers.csv` rows as well as PBKDF2-hashed accounts) and ensures an Admin account exists.
3. `CatalogManager.loadOrSeedSampleData()` loads movies, cinemas, screens, and shows, seeding defaults only when empty.
4. `BookingManager.restoreBookings()` reloads all persisted bookings, attaches them to customers, and marks seats of non-cancelled bookings as occupied.
5. Every new booking is reloaded via `findById()` to verify booking ID, seat count, and total before confirming; every cancellation persists to storage before releasing seats in memory.
