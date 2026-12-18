# Interview Notes: Concurrency & Locking Deep Dive

## Question:
> **"If two customers request the last slot simultaneously, how do you guarantee only one gets it?"**

---

## 1. Simple High-Level Answer
Even if 100 threads hit our backend at the exact same millisecond (verified using a `CountDownLatch`), we combine **database-level locking**, **optimistic versioning**, **unique constraints**, and **Java-side synchronization** so that **MySQL acts as the single source of truth** and physically allows only **one transaction** to claim that last slot:

1. **Java-Side Guard (`SlotLockManager`)**:
   - Each registration number acquires a per-vehicle `ReentrantLock`, preventing the same vehicle from racing against itself across two gates.
   - Multi-slot operations acquire locks in ascending `slotId` order to prevent Java-level lock-inversion deadlocks.
   - `AtomicInteger` tracks free slot counts cleanly without `synchronized` bottlenecks on mutable integers.
   *(Note: Java locks only protect a single JVM! If you run 2+ app servers, DB locking is what guarantees correctness.)*

2. **Database-Side Pessimistic Locking (`FOR UPDATE SKIP LOCKED`)**:
   - Inside a transaction (`conn.setAutoCommit(false)`), we query:
     ```sql
     SELECT slot_id, floor_no, slot_no, slot_type, status, version
     FROM parking_slot
     WHERE status = 'AVAILABLE' AND slot_type = ?
     ORDER BY floor_no ASC, slot_no ASC
     LIMIT 1
     FOR UPDATE SKIP LOCKED;
     ```
   - Thread A's InnoDB transaction acquires an **exclusive row lock** on that last slot.
   - Thread B runs the same query concurrently. Because of `SKIP LOCKED`, InnoDB **skips** the locked row instead of blocking or returning the same row. Finding no other `AVAILABLE` row, Thread B immediately returns empty and throws `ParkingFullException`.
   - Thread A updates the slot to `OCCUPIED`, inserts `parking_record`, logs `audit_log`, and calls `conn.commit()`.

3. **Optimistic Locking (`version` column) — Second Safety Net**:
   - Even if a slot were ever selected without a lock, our update executes:
     ```sql
     UPDATE parking_slot
     SET status = 'OCCUPIED', version = version + 1
     WHERE slot_id = ? AND version = ?;
     ```
   - Only the first updater sees `version = oldVersion` and gets `rowCount == 1`. Any stale updater gets `rowCount == 0`, rolls back, and throws `SlotUnavailableException`.

4. **Database `UNIQUE` Constraints on Generated Columns — Final Safety Net**:
   - `parking_record` defines two stored generated columns:
     - `active_vehicle_id = CASE WHEN is_active = TRUE THEN vehicle_id ELSE NULL END` (`UNIQUE`)
     - `active_slot_id = CASE WHEN is_active = TRUE THEN slot_id ELSE NULL END` (`UNIQUE`)
   - Because MySQL allows multiple `NULL`s in a `UNIQUE` index, historical exited records never conflict—but **two active records for the same slot or same vehicle are physically impossible** at the storage-engine level.

5. **Deadlock Handling (`DeadlockRetryExecutor`)**:
   - If InnoDB detects a deadlock (`SQLState 40001` / error `1213`), our service rolls back and automatically retries with exponential backoff + jitter.

---

## 2. Trade-Offs (Great Follow-Up Talking Points)

### Pessimistic Locking vs. Optimistic Locking
| Aspect | Pessimistic (`FOR UPDATE SKIP LOCKED`) | Optimistic (`version` column) |
|---|---|---|
| **How it works** | Locks row immediately during `SELECT` | Reads without lock; checks `version` at `UPDATE` |
| **Under high contention (last slot race)** | Winner proceeds; losers skip immediately with `SKIP LOCKED` | Many threads read the same slot, all but one fail at `UPDATE` and must retry |
| **Throughput when many slots are free** | High—`SKIP LOCKED` lets 20 threads grab 20 different slots in parallel without waiting | High, until contention spikes on the last few slots |
| **Our choice** | **Primary mechanism** (great for slot allocation!) | **Secondary safety net** (`WHERE slot_id=? AND version=?`) |

### Why `FOR UPDATE SKIP LOCKED` instead of plain `FOR UPDATE`?
- With plain `FOR UPDATE`, if 50 cars arrive at once and slots `1..50` are free, Thread 1 locks Slot 1, and **Threads 2–50 all block waiting on Slot 1** (head-of-line blocking), only to discover Slot 1 is `OCCUPIED` after Thread 1 commits!
- With `FOR UPDATE SKIP LOCKED` (available in MySQL 8.0+), Thread 2 **immediately skips locked Slot 1 and locks Slot 2**, Thread 3 grabs Slot 3, etc. Parallel throughput jumps dramatically with zero wasted waiting.

### Why keep `UNIQUE` constraints when we already have locks?
- Defense in depth: locks live inside transactions; constraints live on the schema forever. Even if a future developer writes a buggy SQL script or bypasses `ParkingLotService`, MySQL refuses to corrupt active occupancy data.
