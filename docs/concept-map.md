# Programming in Java Concept Map

References follow the Programming in Java (`25CSE0202`) syllabus across Phase 1 and Phase 2 implementations.

| Concept | CineBook Implementation | Status |
|---|---|---|
| OOP, inheritance, abstraction, encapsulation (CLO01) | Abstract `User` extended by `Customer` and `Admin`; `BookingRepository`, `UserRepository`, `CatalogRepository` interfaces implemented by both JDBC and CSV repositories. | Implemented and compiled (`--release 21`) |
| Strings, validation, password security (CLO01) | `ValidationUtil`, `CsvUtil`, `PasswordUtil` (PBKDF2-HMAC-SHA256 salted hashes with legacy compatibility). | Implemented and tested |
| Exception handling (CLO01) | Controlled `IllegalArgumentException` validation in managers; `SQLException` translated to `IOException` with SQLState checks (`23000`) and transactional rollbacks. | Implemented and tested |
| Collections & searching (CLO02) | `LinkedHashMap` indices in `CatalogManager` and `AuthManager`; `LinkedHashSet` duplicate-seat rejection in `BookingManager`. | Implemented and tested |
| Synchronization & concurrency (CLO03) | `synchronized` methods across `BookingManager`, `SeatHoldManager`, `CatalogManager`, `AuthManager`, and file repositories; daemon `ScheduledExecutorService` background expiry cleanup for temporary seat holds (`cinebook-hold-cleanup`). | Implemented and tested |
| JDBC / relational persistence (CLO04) | `DatabaseConfig`, `JdbcConnectionManager`, `SchemaInitializer`, `JdbcUserRepository`, `JdbcCatalogRepository`, `JdbcBookingRepository`, `sql/schema.sql`, `mysql-connector-j-8.4.0.jar`. | Implemented, compiled, and verified live against MySQL 8.0 |
| Lambdas & Stream API (CLO04) | `CatalogManager.searchMovies`, `BookingManager` seat lookups, `ReportService` (`Collectors.groupingBy`, `counting`, `summingDouble`), `ConsolePrinter` show availability. | Implemented and tested |
| Generics (CLO04) | Typed repositories, `Map<String, Show>`, `List<Booking>`, Java `record` DTOs (`ShowOccupancyRow`, `OverallSummary`, `ImportResult`, `SyncResult`). | Implemented and compiled |
| File I/O & CSV integration (CLO04) | `CsvUtil` atomic temp-file replacement (`ATOMIC_MOVE` fallback `REPLACE_EXISTING`), `File*Repository`, `CsvImportExportService` (`.csv` and `.dat` import, CSV exports, CSV-to-DB migration). | Implemented and tested |
