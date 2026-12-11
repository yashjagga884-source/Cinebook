# CineBook Problem and Scope

## Problem statement

A small cinema needs a consistent way to display movie performances and seat availability while preventing the same seat from being sold twice. CineBook is an academic Java console application that lets customers browse movies and shows, reserve available seats, and cancel bookings, while letting administrators manage the catalogue, inspect Stream analytics, and import/export CSV records on top of MySQL 8.0 JDBC persistence with automatic CSV fallback.

## Intended users and context

- **Customer:** registers, logs in, browses/searches movies, views show seat maps, books seats, views booking history, and cancels active bookings.
- **Administrator:** logs in with `ADMIN` role, manages movies, cinemas, screens, and scheduled shows, views/cancels bookings across customers, reviews Stream-based occupancy and revenue reports, and runs CSV import/export or CSV-to-JDBC migration.
- **Context:** Java console application targeting JDK 21+ and MySQL 8.0 (with local UTF-8 CSV fallback when MySQL is unavailable).

## Measurable objectives

1. Persist users, movies, cinemas, screens, shows, bookings, and booked seats in MySQL 8.0 via JDBC (`PreparedStatement`, transactions, foreign keys, and `uq_active_show_seat` active-seat constraint).
2. Fall back cleanly to UTF-8 CSV repositories when `storage.mode=auto` and MySQL is unconfigured or unreachable, and fail explicitly when `storage.mode=jdbc` cannot connect.
3. Restore active bookings and occupied seats on startup; reload-verify newly saved bookings; persist cancellations before releasing seats so cancelled seats can be rebooked.
4. Provide Admin CRUD for movies, cinemas, screens, and shows while guarding referential integrity (preventing deletion of movies with shows or shows with bookings).
5. Generate Stream-based analytics reports (active bookings/revenue by movie, show occupancy %, overall summary) and support atomic CSV export, movie import (`.csv` and `.dat`), and CSV-to-active-storage sync.

## Boundaries and assumptions

- Targets JDK 21+ compatibility (`--release 21`) with `mysql-connector-j-8.4.0.jar` in `lib/` (plain `javac` build, no Maven/Gradle required).
- Single-process console UI; concurrent booking safety at the database layer is reinforced via InnoDB transactions and `uq_active_show_seat`.
- Phase 1 evidence files under `docs/evidence/` are preserved as historical baseline artifacts; Phase 2 verification records are tracked in `docs/validation.md` and `test/CineBookPhase2Test.java`.
