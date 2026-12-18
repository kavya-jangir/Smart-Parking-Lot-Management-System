# Smart Parking Lot Management System

A production-quality, console-driven **Smart Parking Lot Management System** built from scratch using **Core Java (JDK 17+)**, **JDBC**, and **MySQL 8 (InnoDB)**—with **zero frameworks** (no Spring, no Hibernate/JPA, no Lombok).

## Key Features
- **3 Floors × 20 Slots = 60 Slots**: `SMALL` (slots 1–6), `MEDIUM` (slots 7–14), `LARGE` (slots 15–20) per floor, seeded via JDBC batch processing.
- **OOP & Design Patterns**:
  - `Vehicle` abstract class → `Bike`, `Car`, `Suv` (Template Method + Polymorphic fee calculation).
  - **Strategy Pattern**: switchable `NearestToEntranceStrategy` and `FloorBalancingStrategy` with smart fallback (`BIKE`: `SMALL → MEDIUM → LARGE`, `CAR`: `MEDIUM → LARGE`, `SUV`: `LARGE` only).
  - **DAO Pattern**: clean interfaces + pure JDBC `PreparedStatement` implementations for `Vehicle`, `ParkingSlot`, `ParkingRecord`, `Payment`, `AuditLog`, and `Report`.
- **Custom `BlockingQueue` Connection Pool**: configurable pool size, live `isValid()` health checks, try-with-resources proxy return, and graceful shutdown (`ConnectionPool`).
- **Single-Transaction Exit**: fee calculation, payment authorization/persistence, and slot release run in one ACID transaction; payment failures roll back cleanly leaving the slot `OCCUPIED`.
- **Printable Tickets, Receipts & Live ASCII Dashboard**: floor-wise occupancy grid, today's revenue, and 7 SQL analytics reports.

---

## Architecture Diagram

```mermaid
flowchart TD
    UI["ConsoleApplication (Menu CLI)"] --> SVC["ParkingLotService / ReportService"]
    SVC --> STRAT["SlotAllocationStrategy\n(NearestToEntrance | FloorBalancing)"]
    SVC --> CONC["Concurrency Layer\n(SlotLockManager + DeadlockRetryExecutor)"]
    SVC --> GW["PaymentGateway\n(SimulatedPaymentGateway)"]
    SVC --> DAO["JDBC DAOs\n(Vehicle, ParkingSlot, ParkingRecord, Payment, AuditLog, Report)"]
    DAO --> POOL["Custom ConnectionPool\n(BlockingQueue + Validation + Proxy)"]
    POOL --> DB[("MySQL 8 InnoDB\nsmart_parking")]
```

---

## ER Diagram

```mermaid
erDiagram
    VEHICLE ||--o{ PARKING_RECORD : "parks via"
    PARKING_SLOT ||--o{ PARKING_RECORD : "assigned to"
    PARKING_RECORD ||--o| PAYMENT : "settled by"

    VEHICLE {
        int vehicle_id PK
        varchar registration_number UK
        enum vehicle_type "BIKE|CAR|SUV"
        varchar owner_name
        datetime created_at
    }
    PARKING_SLOT {
        int slot_id PK
        int floor_no "1..3"
        int slot_no "1..20"
        enum slot_type "SMALL|MEDIUM|LARGE"
        enum status "AVAILABLE|OCCUPIED|MAINTENANCE"
        int version "optimistic lock"
    }
    PARKING_RECORD {
        bigint record_id PK
        varchar ticket_code UK
        int vehicle_id FK
        int slot_id FK
        datetime entry_time
        datetime exit_time
        int billed_hours
        decimal fee_amount
        boolean is_active
        int active_vehicle_id UK "generated when active"
        int active_slot_id UK "generated when active"
    }
    PAYMENT {
        bigint payment_id PK
        bigint record_id FK, UK
        decimal amount
        enum payment_mode "CASH|UPI|CARD"
        enum payment_status "PENDING|SUCCESS|FAILED"
        varchar transaction_ref UK
        datetime paid_at
    }
    AUDIT_LOG {
        bigint log_id PK
        varchar event_type
        varchar registration_number
        varchar slot_label
        varchar details
        datetime created_at
    }
```

---

## How Concurrency Is Guaranteed
1. **MySQL Row-Level Pessimistic Locking (`FOR UPDATE SKIP LOCKED`)**:
   Inside `setAutoCommit(false)`, slot allocation executes:
   ```sql
   SELECT slot_id, floor_no, slot_no, slot_type, status, version
   FROM parking_slot
   WHERE status = 'AVAILABLE' AND slot_type = ?
   ORDER BY floor_no ASC, slot_no ASC
   LIMIT 1
   FOR UPDATE SKIP LOCKED
   ```
   Concurrent threads skip rows already locked by another transaction instead of piling up behind a lock or reading the same slot.
2. **Optimistic Version Safety Net**:
   Slot updates require `WHERE slot_id = ? AND version = ?` and increment `version = version + 1`.
3. **Database-Level Unique Constraints on Active Records**:
   Generated columns `active_vehicle_id` and `active_slot_id` (non-NULL only while `is_active = TRUE`) with `UNIQUE` indexes prevent duplicate active parking sessions or double-occupied slots even if application code has a bug.
4. **Java-Side Coordination & Deadlock Recovery**:
   - `SlotLockManager` provides per-registration `ReentrantLock`, consistent ascending `slotId` lock ordering, and `AtomicInteger` counters.
   - `DeadlockRetryExecutor` retries MySQL deadlock errors (`SQLState 40001` / error `1213`) with exponential backoff + jitter.

---

## Setup & Running

### 1. Initialize MySQL 8 Schema
```bash
mysql -u root -p < sql/schema.sql
# Optional (the Java app also seeds all 60 slots automatically via JDBC batch):
mysql -u root -p < sql/seed.sql
```

### 2. Configure `db.properties`
```bash
cp db.properties.example db.properties
```
Edit `db.properties` and set your `db.username` and `db.password` (never commit `db.properties`).

### 3. Run JUnit 5 Tests
```bash
mvn test
```

### 4. Run the 100-Thread Concurrency Demo
```bash
mvn compile
java -cp "target/classes;path/to/mysql-connector-j-8.0.33.jar" com.smartparking.concurrency.ConcurrencyDemo
```

### 5. Run the Console Application
```bash
mvn compile
java -cp "target/classes;path/to/mysql-connector-j-8.0.33.jar" com.smartparking.ui.ConsoleApplication
```
*(You can also run `ConsoleApplication` or `ConcurrencyDemo` directly from your IDE.)*
