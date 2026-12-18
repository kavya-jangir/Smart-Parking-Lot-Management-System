package com.smartparking.service;

import com.smartparking.concurrency.DeadlockRetryExecutor;
import com.smartparking.concurrency.SlotLockManager;
import com.smartparking.config.AppConfig;
import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.AuditLogDao;
import com.smartparking.dao.ParkingRecordDao;
import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.dao.PaymentDao;
import com.smartparking.dao.VehicleDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.exception.InvalidRegistrationException;
import com.smartparking.exception.ParkingException;
import com.smartparking.exception.ParkingFullException;
import com.smartparking.exception.PaymentFailedException;
import com.smartparking.exception.SlotUnavailableException;
import com.smartparking.exception.VehicleAlreadyParkedException;
import com.smartparking.exception.VehicleNotFoundException;
import com.smartparking.model.AuditLog;
import com.smartparking.model.ExitReceipt;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.Payment;
import com.smartparking.model.PaymentMode;
import com.smartparking.model.PaymentStatus;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleType;
import com.smartparking.strategy.SlotAllocationStrategy;
import com.smartparking.util.RegistrationValidator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Core application service orchestrating vehicle entry, single-transaction exit + payment + slot release,
 * cache synchronization (with MySQL as source of truth), deadlock retry, and audit logging.
 */
public class ParkingLotService {

    private final AppConfig config;
    private final ConnectionPool pool;
    private final VehicleDao vehicleDao;
    private final ParkingSlotDao slotDao;
    private final ParkingRecordDao recordDao;
    private final PaymentDao paymentDao;
    private final AuditLogDao auditLogDao;
    private final PaymentGateway paymentGateway;
    private final SlotLockManager lockManager;
    private final DeadlockRetryExecutor retryExecutor;

    private volatile SlotAllocationStrategy allocationStrategy;

    // Fast in-memory lookup caches (always kept consistent with MySQL)
    private final Map<String, ParkingRecord> activeRecordCache = new HashMap<>();
    private final Map<Integer, ParkingSlot> slotCache = new HashMap<>();
    private final ReentrantReadWriteLock cacheLock = new ReentrantReadWriteLock();

    public ParkingLotService(AppConfig config,
                             ConnectionPool pool,
                             VehicleDao vehicleDao,
                             ParkingSlotDao slotDao,
                             ParkingRecordDao recordDao,
                             PaymentDao paymentDao,
                             AuditLogDao auditLogDao,
                             PaymentGateway paymentGateway,
                             SlotAllocationStrategy allocationStrategy,
                             SlotLockManager lockManager) {
        this.config = config;
        this.pool = pool;
        this.vehicleDao = vehicleDao;
        this.slotDao = slotDao;
        this.recordDao = recordDao;
        this.paymentDao = paymentDao;
        this.auditLogDao = auditLogDao;
        this.paymentGateway = paymentGateway;
        this.allocationStrategy = allocationStrategy;
        this.lockManager = lockManager;
        this.retryExecutor = new DeadlockRetryExecutor(
                config.getDeadlockMaxRetries(),
                config.getDeadlockBackoffMillis()
        );
    }

    /**
     * Synchronizes in-memory {@link HashMap} caches and {@link SlotLockManager} counters from MySQL.
     */
    public void refreshCachesFromDb() throws DatabaseConnectionException {
        try {
            List<ParkingSlot> slots = slotDao.findAll();
            List<ParkingRecord> activeRecords = recordDao.findAllActive();

            cacheLock.writeLock().lock();
            try {
                slotCache.clear();
                for (ParkingSlot slot : slots) {
                    slotCache.put(slot.getSlotId(), slot);
                }
                activeRecordCache.clear();
                for (ParkingRecord record : activeRecords) {
                    activeRecordCache.put(record.getRegistrationNumber(), record);
                }
                lockManager.syncCountersFromSlots(slots);
            } finally {
                cacheLock.writeLock().unlock();
            }
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to refresh caches from database: " + e.getMessage(), e);
        }
    }

    /**
     * Registers a vehicle explicitly without parking it immediately.
     */
    public Vehicle registerVehicle(String rawRegNo, VehicleType vehicleType, String ownerName)
            throws ParkingException {
        String regNo = RegistrationValidator.normalizeAndValidate(rawRegNo);
        try {
            Optional<Vehicle> existing = vehicleDao.findByRegistrationNumber(regNo);
            if (existing.isPresent()) {
                return existing.get();
            }
            Vehicle inserted = vehicleDao.insert(Vehicle.of(regNo, vehicleType, ownerName));
            recordAuditBestEffort("VEHICLE_REGISTERED", regNo, null,
                    "Type=" + vehicleType + (ownerName != null ? ", Owner=" + ownerName : ""));
            return inserted;
        } catch (SQLIntegrityConstraintViolationException dup) {
            try {
                return vehicleDao.findByRegistrationNumber(regNo)
                        .orElseThrow(() -> new DatabaseConnectionException("Concurrent registration conflict.", dup));
            } catch (SQLException e) {
                throw new DatabaseConnectionException("Database error reading vehicle after conflict.", e);
            }
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to register vehicle " + regNo + ": " + e.getMessage(), e);
        }
    }

    /**
     * Parks a vehicle using the current system timestamp.
     */
    public ParkingTicket parkVehicle(String rawRegNo, VehicleType vehicleType, String ownerName)
            throws ParkingException {
        return parkVehicle(rawRegNo, vehicleType, ownerName, LocalDateTime.now());
    }

    /**
     * Atomically registers (if new), checks duplicate active entry, allocates & locks an available slot
     * via {@code FOR UPDATE SKIP LOCKED}, updates slot version, creates {@link ParkingRecord}, and logs audit.
     */
    public ParkingTicket parkVehicle(String rawRegNo,
                                     VehicleType vehicleType,
                                     String ownerName,
                                     LocalDateTime entryTime) throws ParkingException {
        String regNo = RegistrationValidator.normalizeAndValidate(rawRegNo);
        ReentrantLock regLock = lockManager.getRegistrationLock(regNo);
        regLock.lock();
        try {
            return retryExecutor.executeWithRetry(() -> executeParkTransaction(regNo, vehicleType, ownerName, entryTime));
        } finally {
            regLock.unlock();
        }
    }

    private ParkingTicket executeParkTransaction(String regNo,
                                                 VehicleType requestedType,
                                                 String ownerName,
                                                 LocalDateTime entryTime) throws ParkingException, SQLException {
        try (Connection conn = pool.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                Vehicle vehicle = findOrRegisterVehicleInTx(conn, regNo, requestedType, ownerName);

                // Prevent entering while already parked
                if (recordDao.findActiveByRegistrationNumberForUpdate(conn, regNo).isPresent()) {
                    throw new VehicleAlreadyParkedException(regNo);
                }

                // Pessimistically lock an available slot via FOR UPDATE SKIP LOCKED
                ParkingSlot chosenSlot = allocationStrategy
                        .selectAndLockSlot(conn, vehicle.getVehicleType(), slotDao)
                        .orElseThrow(() -> new ParkingFullException(
                                "No available slot for " + vehicle.getVehicleType() + " (" + regNo + ")"
                        ));

                ParkingRecord createdRecord;
                ReentrantLock slotLock = lockManager.getSlotLock(chosenSlot.getSlotId());
                slotLock.lock();
                try {
                    boolean updated = slotDao.updateStatusWithVersion(
                            conn,
                            chosenSlot.getSlotId(),
                            SlotStatus.OCCUPIED,
                            chosenSlot.getVersion()
                    );
                    if (!updated) {
                        throw new SlotUnavailableException(
                                "Optimistic version conflict on slot " + chosenSlot.getSlotLabel()
                        );
                    }

                    String ticketCode = generateTicketCode();
                    ParkingRecord toInsert = new ParkingRecord(
                            0L,
                            ticketCode,
                            vehicle.getVehicleId(),
                            regNo,
                            vehicle.getVehicleType(),
                            chosenSlot.getSlotId(),
                            chosenSlot.getFloorNo(),
                            chosenSlot.getSlotNo(),
                            entryTime,
                            null,
                            null,
                            null,
                            true
                    );

                    try {
                        createdRecord = recordDao.insert(conn, toInsert);
                    } catch (SQLIntegrityConstraintViolationException constraintEx) {
                        String msg = constraintEx.getMessage() != null ? constraintEx.getMessage() : "";
                        if (msg.contains("uq_active_vehicle")) {
                            throw new VehicleAlreadyParkedException(regNo, constraintEx);
                        }
                        throw new SlotUnavailableException(
                                "Slot " + chosenSlot.getSlotLabel() + " is already occupied.", constraintEx
                        );
                    }

                    auditLogDao.insert(conn, new AuditLog(
                            0L,
                            "VEHICLE_ENTRY",
                            regNo,
                            chosenSlot.getSlotLabel(),
                            "Ticket=" + ticketCode + ", Strategy=" + allocationStrategy.getName(),
                            entryTime
                    ));

                    conn.commit();

                    // Update cache only after DB commit succeeds
                    chosenSlot.setStatus(SlotStatus.OCCUPIED);
                    chosenSlot.setVersion(chosenSlot.getVersion() + 1);
                    updateCachesAfterEntry(createdRecord, chosenSlot);

                    return new ParkingTicket(
                            ticketCode,
                            regNo,
                            vehicle.getVehicleType(),
                            chosenSlot.getSlotId(),
                            chosenSlot.getFloorNo(),
                            chosenSlot.getSlotNo(),
                            chosenSlot.getSlotType(),
                            entryTime
                    );
                } finally {
                    slotLock.unlock();
                }
            } catch (Exception ex) {
                rollbackQuietly(conn);
                throw ex;
            } finally {
                restoreAutoCommitQuietly(conn, originalAutoCommit);
            }
        }
    }

    /**
     * Exits a vehicle using the current system timestamp and default lost-ticket flag (false).
     */
    public ExitReceipt exitVehicle(String rawRegNo, PaymentMode paymentMode) throws ParkingException {
        return exitVehicle(rawRegNo, paymentMode, LocalDateTime.now(), false);
    }

    /**
     * Exits a vehicle, calculates fee, charges payment, persists payment, and releases the slot
     * within a SINGLE database transaction. If payment or payment insertion fails, rolls back everything.
     */
    public ExitReceipt exitVehicle(String rawRegNo,
                                   PaymentMode paymentMode,
                                   LocalDateTime exitTime,
                                   boolean lostTicket) throws ParkingException {
        String regNo = RegistrationValidator.normalizeAndValidate(rawRegNo);
        ReentrantLock regLock = lockManager.getRegistrationLock(regNo);
        regLock.lock();
        try {
            return retryExecutor.executeWithRetry(() -> executeExitTransaction(regNo, paymentMode, exitTime, lostTicket));
        } finally {
            regLock.unlock();
        }
    }

    private ExitReceipt executeExitTransaction(String regNo,
                                               PaymentMode paymentMode,
                                               LocalDateTime exitTime,
                                               boolean lostTicket) throws ParkingException, SQLException {
        try (Connection conn = pool.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                ParkingRecord active = recordDao.findActiveByRegistrationNumberForUpdate(conn, regNo)
                        .orElseThrow(() -> new VehicleNotFoundException(
                                "No active parking record found for vehicle: " + regNo
                        ));

                if (exitTime.isBefore(active.getEntryTime())) {
                    throw new IllegalArgumentException("Exit time cannot precede entry time.");
                }

                ParkingSlot slot = slotDao.lockSlotByIdForUpdate(conn, active.getSlotId())
                        .orElseThrow(() -> new SlotUnavailableException(
                                "Assigned slot not found for id=" + active.getSlotId()
                        ));

                Vehicle vehicle = Vehicle.of(
                        active.getVehicleId(),
                        active.getRegistrationNumber(),
                        active.getVehicleType(),
                        null,
                        null
                );

                Duration stayDuration = Duration.between(active.getEntryTime(), exitTime);
                long billedHours = vehicle.calculateBilledHours(stayDuration);
                BigDecimal totalFee = vehicle.calculateParkingFee(stayDuration);

                boolean lostTicketApplied = false;
                if (lostTicket && config.isLostTicketEnabled()) {
                    totalFee = totalFee.add(config.getLostTicketPenalty());
                    lostTicketApplied = true;
                }

                boolean overstayApplied = false;
                if (config.isOverstayEnabled() && billedHours > config.getOverstayThresholdHours()) {
                    totalFee = totalFee.add(config.getOverstaySurcharge());
                    overstayApplied = true;
                }
                totalFee = totalFee.setScale(2, RoundingMode.HALF_UP);

                // Step 1: mark record exited in TX
                boolean recordUpdated = recordDao.completeExit(
                        conn,
                        active.getRecordId(),
                        exitTime,
                        (int) billedHours,
                        totalFee
                );
                if (!recordUpdated) {
                    throw new VehicleNotFoundException("Active session already closed for: " + regNo);
                }

                // Step 2: authorize payment; failure rolls back record update & keeps slot OCCUPIED
                String txRef = paymentGateway.charge(active.getTicketCode(), totalFee, paymentMode);

                // Step 3: insert payment row in TX; SQL failure also rolls back everything
                try {
                    paymentDao.insert(conn, new Payment(
                            0L,
                            active.getRecordId(),
                            totalFee,
                            paymentMode,
                            PaymentStatus.SUCCESS,
                            txRef,
                            exitTime
                    ));
                } catch (SQLException paymentSqlEx) {
                    throw new PaymentFailedException(
                            "Payment persistence failed for ticket " + active.getTicketCode() + ": " + paymentSqlEx.getMessage(),
                            paymentSqlEx
                    );
                }

                // Step 4: release slot ONLY after payment & payment persistence succeed
                ReentrantLock slotLock = lockManager.getSlotLock(slot.getSlotId());
                slotLock.lock();
                try {
                    boolean released = slotDao.updateStatusWithVersion(
                            conn,
                            slot.getSlotId(),
                            SlotStatus.AVAILABLE,
                            slot.getVersion()
                    );
                    if (!released) {
                        throw new SlotUnavailableException("Slot version conflict while releasing " + slot.getSlotLabel());
                    }

                    auditLogDao.insert(conn, new AuditLog(
                            0L,
                            "VEHICLE_EXIT",
                            regNo,
                            slot.getSlotLabel(),
                            "Fee=" + totalFee + ", Mode=" + paymentMode + ", Tx=" + txRef,
                            exitTime
                    ));

                    conn.commit();

                    slot.setStatus(SlotStatus.AVAILABLE);
                    slot.setVersion(slot.getVersion() + 1);
                    updateCachesAfterExit(regNo, slot);

                    return new ExitReceipt(
                            active.getTicketCode(),
                            regNo,
                            active.getVehicleType(),
                            slot.getFloorNo(),
                            slot.getSlotNo(),
                            active.getEntryTime(),
                            exitTime,
                            stayDuration,
                            billedHours,
                            totalFee,
                            paymentMode,
                            txRef,
                            lostTicketApplied,
                            overstayApplied
                    );
                } finally {
                    slotLock.unlock();
                }
            } catch (PaymentFailedException pfe) {
                rollbackQuietly(conn);
                recordAuditBestEffort("PAYMENT_FAILED_ROLLBACK", regNo, null, pfe.getMessage());
                throw pfe;
            } catch (Exception ex) {
                rollbackQuietly(conn);
                throw ex;
            } finally {
                restoreAutoCommitQuietly(conn, originalAutoCommit);
            }
        }
    }

    private Vehicle findOrRegisterVehicleInTx(Connection conn,
                                              String regNo,
                                              VehicleType requestedType,
                                              String ownerName) throws SQLException {
        Optional<Vehicle> existing = vehicleDao.findByRegistrationNumber(conn, regNo);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return vehicleDao.insert(conn, Vehicle.of(regNo, requestedType, ownerName));
        } catch (SQLIntegrityConstraintViolationException race) {
            return vehicleDao.findByRegistrationNumber(conn, regNo)
                    .orElseThrow(() -> race);
        }
    }

    private void updateCachesAfterEntry(ParkingRecord record, ParkingSlot occupiedSlot) {
        cacheLock.writeLock().lock();
        try {
            activeRecordCache.put(record.getRegistrationNumber(), record);
            slotCache.put(occupiedSlot.getSlotId(), occupiedSlot);
            lockManager.onSlotOccupied(occupiedSlot.getFloorNo());
        } finally {
            cacheLock.writeLock().unlock();
        }
    }

    private void updateCachesAfterExit(String regNo, ParkingSlot releasedSlot) {
        cacheLock.writeLock().lock();
        try {
            activeRecordCache.remove(regNo);
            slotCache.put(releasedSlot.getSlotId(), releasedSlot);
            lockManager.onSlotReleased(releasedSlot.getFloorNo());
        } finally {
            cacheLock.writeLock().unlock();
        }
    }

    /**
     * Returns fast cached view of active vehicles, refreshing from DB if requested or uninitialized.
     */
    public List<ParkingRecord> getCurrentlyParkedVehicles() throws DatabaseConnectionException {
        try {
            List<ParkingRecord> dbActive = recordDao.findAllActive();
            cacheLock.writeLock().lock();
            try {
                activeRecordCache.clear();
                for (ParkingRecord r : dbActive) {
                    activeRecordCache.put(r.getRegistrationNumber(), r);
                }
            } finally {
                cacheLock.writeLock().unlock();
            }
            return new ArrayList<>(dbActive);
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to load active vehicles: " + e.getMessage(), e);
        }
    }

    public Optional<ParkingRecord> getCachedActiveRecord(String rawRegNo) throws InvalidRegistrationException {
        String regNo = RegistrationValidator.normalizeAndValidate(rawRegNo);
        cacheLock.readLock().lock();
        try {
            return Optional.ofNullable(activeRecordCache.get(regNo));
        } finally {
            cacheLock.readLock().unlock();
        }
    }

    public List<ParkingRecord> getParkingHistoryByRegistration(String rawRegNo)
            throws InvalidRegistrationException, DatabaseConnectionException {
        String regNo = RegistrationValidator.normalizeAndValidate(rawRegNo);
        try {
            return new ArrayList<>(recordDao.findHistoryByRegistrationNumber(regNo));
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch history for " + regNo, e);
        }
    }

    public BigDecimal getDailyRevenue(LocalDate date) throws DatabaseConnectionException {
        try {
            return paymentDao.getDailyRevenue(date);
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch daily revenue: " + e.getMessage(), e);
        }
    }

    public List<ParkingSlot> getAllSlotsFromDb() throws DatabaseConnectionException {
        try {
            List<ParkingSlot> slots = slotDao.findAll();
            cacheLock.writeLock().lock();
            try {
                slotCache.clear();
                for (ParkingSlot s : slots) {
                    slotCache.put(s.getSlotId(), s);
                }
                lockManager.syncCountersFromSlots(slots);
            } finally {
                cacheLock.writeLock().unlock();
            }
            return slots;
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch parking slots: " + e.getMessage(), e);
        }
    }

    public SlotAllocationStrategy getAllocationStrategy() {
        return allocationStrategy;
    }

    public void setAllocationStrategy(SlotAllocationStrategy allocationStrategy) {
        if (allocationStrategy == null) {
            throw new IllegalArgumentException("allocationStrategy must not be null");
        }
        this.allocationStrategy = allocationStrategy;
    }

    public SlotLockManager getLockManager() {
        return lockManager;
    }

    public AppConfig getConfig() {
        return config;
    }

    private void recordAuditBestEffort(String eventType, String regNo, String slotLabel, String details) {
        try {
            auditLogDao.insert(new AuditLog(0L, eventType, regNo, slotLabel, details, LocalDateTime.now()));
        } catch (Exception ignored) {
            // Audit failure should never mask the primary domain exception
        }
    }

    private static String generateTicketCode() {
        return "TKT-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }

    private static void rollbackQuietly(Connection conn) {
        try {
            if (conn != null && !conn.getAutoCommit()) {
                conn.rollback();
            }
        } catch (SQLException ignored) {
            // Best-effort rollback
        }
    }

    private static void restoreAutoCommitQuietly(Connection conn, boolean originalAutoCommit) {
        try {
            if (conn != null && !conn.isClosed()) {
                conn.setAutoCommit(originalAutoCommit);
            }
        } catch (SQLException ignored) {
            // Best-effort restore
        }
    }
}
