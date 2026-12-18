package com.smartparking;

import com.smartparking.concurrency.ConcurrencyDemo;
import com.smartparking.concurrency.SlotLockManager;
import com.smartparking.config.AppConfig;
import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.AuditLogDao;
import com.smartparking.dao.ParkingRecordDao;
import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.dao.PaymentDao;
import com.smartparking.dao.ReportDao;
import com.smartparking.dao.VehicleDao;
import com.smartparking.dao.jdbc.JdbcAuditLogDao;
import com.smartparking.dao.jdbc.JdbcParkingRecordDao;
import com.smartparking.dao.jdbc.JdbcParkingSlotDao;
import com.smartparking.dao.jdbc.JdbcPaymentDao;
import com.smartparking.dao.jdbc.JdbcReportDao;
import com.smartparking.dao.jdbc.JdbcVehicleDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.exception.ParkingFullException;
import com.smartparking.exception.PaymentFailedException;
import com.smartparking.exception.SlotUnavailableException;
import com.smartparking.exception.VehicleAlreadyParkedException;
import com.smartparking.exception.VehicleNotFoundException;
import com.smartparking.model.ExitReceipt;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.Payment;
import com.smartparking.model.PaymentMode;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.VehicleType;
import com.smartparking.service.ParkingLotService;
import com.smartparking.service.ReportService;
import com.smartparking.service.SimulatedPaymentGateway;
import com.smartparking.service.SlotSeederService;
import com.smartparking.strategy.FloorBalancingStrategy;
import com.smartparking.strategy.NearestToEntranceStrategy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end MySQL 8 integration tests covering all 7 hard test cases,
 * 100-thread concurrency race, transaction rollbacks, and SQL challenge reports.
 */
class ParkingLotIntegrationTest {

    private static AppConfig config;
    private static ConnectionPool pool;
    private static VehicleDao vehicleDao;
    private static ParkingSlotDao slotDao;
    private static ParkingRecordDao recordDao;
    private static PaymentDao paymentDao;
    private static AuditLogDao auditLogDao;
    private static ReportDao reportDao;

    private SimulatedPaymentGateway gateway;
    private ParkingLotService service;
    private ReportService reportService;

    @BeforeAll
    static void initPool() throws Exception {
        config = AppConfig.loadDefault();
        pool = new ConnectionPool(config);
        vehicleDao = new JdbcVehicleDao(pool);
        slotDao = new JdbcParkingSlotDao(pool);
        recordDao = new JdbcParkingRecordDao(pool);
        paymentDao = new JdbcPaymentDao(pool);
        auditLogDao = new JdbcAuditLogDao(pool);
        reportDao = new JdbcReportDao(pool, recordDao, paymentDao);

        new SlotSeederService(slotDao).seedSlotsIfEmpty();
        assertEquals(60, slotDao.countAll(), "Mall must contain 3 floors x 20 slots = 60 slots");
    }

    @AfterAll
    static void closePool() {
        if (pool != null) {
            pool.shutdown();
        }
    }

    @BeforeEach
    void resetDatabaseState() throws Exception {
        ConcurrencyDemo.resetAllParkingState(pool);
        gateway = new SimulatedPaymentGateway();
        service = new ParkingLotService(
                config,
                pool,
                vehicleDao,
                slotDao,
                recordDao,
                paymentDao,
                auditLogDao,
                gateway,
                new NearestToEntranceStrategy(),
                new SlotLockManager()
        );
        service.refreshCachesFromDb();
        reportService = new ReportService(reportDao, auditLogDao);
    }

    @Test
    @DisplayName("Hard Case 1: Two vehicles race simultaneously for the single remaining slot")
    void testTwoVehiclesBookSameSlotSimultaneously() throws Exception {
        // Fill 59 slots leaving 1 LARGE slot
        for (int i = 1; i <= 18; i++) {
            service.parkVehicle(String.format("RJ14BK%04d", i), VehicleType.BIKE, null);
        }
        for (int i = 1; i <= 24; i++) {
            service.parkVehicle(String.format("RJ14CR%04d", i), VehicleType.CAR, null);
        }
        for (int i = 1; i <= 17; i++) {
            service.parkVehicle(String.format("RJ14SV%04d", i), VehicleType.SUV, null);
        }

        ExecutorService exec = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        Future<Object> f1 = exec.submit(() -> attemptPark(ready, go, "MH01AB1111", VehicleType.SUV));
        Future<Object> f2 = exec.submit(() -> attemptPark(ready, go, "MH01AB2222", VehicleType.SUV));

        ready.await();
        go.countDown();

        Object r1 = f1.get();
        Object r2 = f2.get();
        exec.shutdownNow();

        int tickets = (r1 instanceof ParkingTicket ? 1 : 0) + (r2 instanceof ParkingTicket ? 1 : 0);
        int fullErrors = (r1 instanceof ParkingFullException ? 1 : 0) + (r2 instanceof ParkingFullException ? 1 : 0);
        assertEquals(1, tickets, "Exactly one vehicle must win the last slot");
        assertEquals(1, fullErrors, "The second vehicle must fail with ParkingFullException");
        assertEquals(60, recordDao.findAllActive().size());
    }

    @Test
    @DisplayName("Hard Case 1B: 100 threads race simultaneously for last slot (1 wins, 99 ParkingFullException)")
    void testHundredThreadsLastSlotRace() throws Exception {
        ConcurrencyDemo.DemoResult result = ConcurrencyDemo.runLastSlotRace(pool, service, 100, true);
        assertTrue(result.passed(), "Expected 1 success and 99 ParkingFullException, got: " + result);
        assertEquals(1, result.successCount());
        assertEquals(99, result.parkingFullCount());
        assertEquals(0, result.otherFailureCount());
    }

    @Test
    @DisplayName("Hard Case 2: Vehicle cannot enter twice while already parked (case/space normalized)")
    void testVehicleEntersTwiceRejected() throws Exception {
        ParkingTicket ticket = service.parkVehicle("rj14 ab 1234", VehicleType.CAR, "Hemant");
        assertEquals("RJ14AB1234", ticket.registrationNumber());

        assertThrows(VehicleAlreadyParkedException.class,
                () -> service.parkVehicle("RJ14AB1234", VehicleType.CAR, "Hemant"));
        assertEquals(1, recordDao.findAllActive().size());
    }

    @Test
    @DisplayName("Hard Case 3: All 60 slots occupied throws ParkingFullException")
    void testAllSixtySlotsOccupied() throws Exception {
        for (int i = 1; i <= 18; i++) {
            service.parkVehicle(String.format("KA01BK%04d", i), VehicleType.BIKE, null);
        }
        for (int i = 1; i <= 24; i++) {
            service.parkVehicle(String.format("KA02CR%04d", i), VehicleType.CAR, null);
        }
        for (int i = 1; i <= 18; i++) {
            service.parkVehicle(String.format("KA03SV%04d", i), VehicleType.SUV, null);
        }

        assertEquals(60, recordDao.findAllActive().size());
        assertEquals(0, service.getLockManager().getAvailableCount());

        assertThrows(ParkingFullException.class,
                () -> service.parkVehicle("KA04BK9999", VehicleType.BIKE, null));
        assertThrows(ParkingFullException.class,
                () -> service.parkVehicle("KA04CR9999", VehicleType.CAR, null));
        assertThrows(ParkingFullException.class,
                () -> service.parkVehicle("KA04SV9999", VehicleType.SUV, null));
    }

    @Test
    @DisplayName("Hard Case 4: Exit without an active entry record throws VehicleNotFoundException")
    void testExitWithoutEntryRecord() {
        assertThrows(VehicleNotFoundException.class,
                () -> service.exitVehicle("RJ14ZZ9999", PaymentMode.UPI));
    }

    @Test
    @DisplayName("Hard Case 5A: Gateway payment failure rolls back exit and keeps slot OCCUPIED")
    void testPaymentGatewayFailureRollback() throws Exception {
        LocalDateTime entry = LocalDateTime.now().minusMinutes(130); // 2h10m -> 3h billed
        ParkingTicket ticket = service.parkVehicle("DL08CC4321", VehicleType.CAR, "Neha", entry);

        gateway.setForceFailure(true);
        assertThrows(PaymentFailedException.class,
                () -> service.exitVehicle("DL08CC4321", PaymentMode.CARD, entry.plusMinutes(130), false));

        // Verify rollback: record still active, slot still OCCUPIED, no payment persisted
        ParkingRecord active = recordDao.findActiveByRegistrationNumber("DL08CC4321").orElseThrow();
        assertTrue(active.isActive());
        ParkingSlot slot = slotDao.findById(ticket.slotId()).orElseThrow();
        assertEquals(SlotStatus.OCCUPIED, slot.getStatus());
        assertTrue(paymentDao.findByRecordId(active.getRecordId()).isEmpty());

        // Recovery: disable forced failure and exit cleanly
        gateway.setForceFailure(false);
        ExitReceipt receipt = service.exitVehicle("DL08CC4321", PaymentMode.UPI, entry.plusMinutes(130), false);
        assertEquals(3L, receipt.billedHours());
        assertEquals(new BigDecimal("80.00"), receipt.totalAmount());
        assertEquals(SlotStatus.AVAILABLE, slotDao.findById(ticket.slotId()).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("Hard Case 5B: SQL failure while inserting Payment rolls back record update and keeps slot OCCUPIED")
    void testPaymentInsertionSqlFailureRollback() throws Exception {
        PaymentDao failingPaymentDao = new JdbcPaymentDao(pool) {
            @Override
            public Payment insert(Connection conn, Payment payment) throws SQLException {
                throw new SQLException("Simulated payment table write failure");
            }
        };
        ParkingLotService svcWithBrokenPaymentDao = new ParkingLotService(
                config, pool, vehicleDao, slotDao, recordDao, failingPaymentDao, auditLogDao,
                gateway, new NearestToEntranceStrategy(), new SlotLockManager()
        );
        svcWithBrokenPaymentDao.refreshCachesFromDb();

        LocalDateTime entry = LocalDateTime.now().minusHours(2);
        ParkingTicket ticket = svcWithBrokenPaymentDao.parkVehicle("GJ01XY7777", VehicleType.SUV, "Raj", entry);

        assertThrows(PaymentFailedException.class,
                () -> svcWithBrokenPaymentDao.exitVehicle("GJ01XY7777", PaymentMode.CASH, entry.plusHours(2), false));

        ParkingRecord active = recordDao.findActiveByRegistrationNumber("GJ01XY7777").orElseThrow();
        assertTrue(active.isActive());
        assertEquals(SlotStatus.OCCUPIED, slotDao.findById(ticket.slotId()).orElseThrow().getStatus());
        assertTrue(paymentDao.findByRecordId(active.getRecordId()).isEmpty());
    }

    @Test
    @DisplayName("Hard Case 6: DB connection failure during exit leaves consistent state and allows retry")
    void testDbConnectionFailureDuringExit() throws Exception {
        LocalDateTime entry = LocalDateTime.now().minusMinutes(60);
        ParkingTicket ticket = service.parkVehicle("UP32AB5555", VehicleType.BIKE, "Aman", entry);

        // Build a shut-down pool to simulate DB connection failure mid-operation
        Properties props = new Properties();
        props.setProperty("db.url", config.getDbUrl());
        props.setProperty("db.username", config.getDbUsername());
        props.setProperty("db.password", config.getDbPassword());
        props.setProperty("pool.initialSize", "0");
        props.setProperty("pool.maxSize", "2");
        AppConfig downConfig = AppConfig.fromProperties(props);
        ConnectionPool downPool = new ConnectionPool(downConfig);
        downPool.shutdown();

        ParkingLotService disconnectedService = new ParkingLotService(
                downConfig, downPool,
                new JdbcVehicleDao(downPool),
                new JdbcParkingSlotDao(downPool),
                new JdbcParkingRecordDao(downPool),
                new JdbcPaymentDao(downPool),
                new JdbcAuditLogDao(downPool),
                gateway,
                new NearestToEntranceStrategy(),
                new SlotLockManager()
        );

        assertThrows(DatabaseConnectionException.class,
                () -> disconnectedService.exitVehicle("UP32AB5555", PaymentMode.UPI));

        // State in real DB remains completely consistent (still parked & slot occupied)
        assertTrue(recordDao.findActiveByRegistrationNumber("UP32AB5555").isPresent());
        assertEquals(SlotStatus.OCCUPIED, slotDao.findById(ticket.slotId()).orElseThrow().getStatus());

        // Retry with healthy service succeeds cleanly
        ExitReceipt receipt = service.exitVehicle("UP32AB5555", PaymentMode.UPI, entry.plusMinutes(60), false);
        assertEquals(new BigDecimal("20.00"), receipt.totalAmount());
        assertEquals(SlotStatus.AVAILABLE, slotDao.findById(ticket.slotId()).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("Hard Case 7: Optimistic version check & DB unique active-slot constraint prevent double occupancy")
    void testTwoVehiclesCannotOccupySameSlotConcurrently() throws Exception {
        ParkingTicket ticket = service.parkVehicle("TN09AA1010", VehicleType.CAR, "Priya");
        ParkingSlot occupiedSlot = slotDao.findById(ticket.slotId()).orElseThrow();

        // 1. Optimistic version mismatch fails (old version = 0, current version = 1)
        try (Connection conn = pool.getConnection()) {
            boolean updatedWithStaleVersion = slotDao.updateStatusWithVersion(
                    conn, occupiedSlot.getSlotId(), SlotStatus.OCCUPIED, 0
            );
            assertFalse(updatedWithStaleVersion, "Stale version update must fail");
        }

        // 2. Even if an app bug tried inserting a second active ParkingRecord into the same slot,
        //    the DB generated column uq_active_slot rejects it!
        var v2 = vehicleDao.insert(com.smartparking.model.Vehicle.of("TN09BB2020", VehicleType.CAR, "Vikram"));
        try (Connection conn = pool.getConnection()) {
            assertThrows(SQLException.class, () -> recordDao.insert(conn, new ParkingRecord(
                    0L,
                    "TKT-BUGGY-DUP-SLOT",
                    v2.getVehicleId(),
                    v2.getRegistrationNumber(),
                    VehicleType.CAR,
                    occupiedSlot.getSlotId(),
                    occupiedSlot.getFloorNo(),
                    occupiedSlot.getSlotNo(),
                    LocalDateTime.now(),
                    null,
                    null,
                    null,
                    true
            )));
        }

        // 3. Also verify FloorBalancingStrategy works cleanly end-to-end
        service.setAllocationStrategy(new FloorBalancingStrategy());
        ParkingTicket second = service.parkVehicle("TN09CC3030", VehicleType.CAR, "Kiran");
        assertNotNull(second.ticketCode());
        assertTrue(second.floorNo() >= 2, "FloorBalancingStrategy should prefer floors with more free slots");
    }

    @Test
    @DisplayName("Reports & 7 SQL challenges execute cleanly with accurate aggregates")
    void testReportsAndSqlChallenges() throws Exception {
        LocalDateTime t1 = LocalDateTime.now().minusMinutes(130); // 3h CAR = 80
        service.parkVehicle("RJ14AB1001", VehicleType.CAR, "Alice", t1);
        service.exitVehicle("RJ14AB1001", PaymentMode.UPI, t1.plusMinutes(130), false);

        LocalDateTime t2 = LocalDateTime.now().minusMinutes(60); // 1h SUV = 60
        service.parkVehicle("RJ14AB1001", VehicleType.CAR, "Alice", t2); // 2nd visit for Alice
        service.exitVehicle("RJ14AB1001", PaymentMode.CARD, t2.plusMinutes(60), false);

        service.parkVehicle("RJ14XY9000", VehicleType.BIKE, "Bob", LocalDateTime.now().minusMinutes(20));

        assertEquals(1, reportService.getCurrentlyParkedVehicles().size());
        assertEquals("CAR", reportService.getVehicleTypeWithHighestRevenue().orElseThrow().vehicleType());
        assertEquals(new BigDecimal("120.00"), reportService.getRevenueForDate(LocalDate.now()));
        assertEquals("RJ14AB1001", reportService.getMostFrequentlyParkedVehicle().orElseThrow().registrationNumber());
        assertTrue(reportService.getNeverUsedSlots().size() >= 58);
        assertTrue(reportService.getAverageParkingDurationMinutes() > 0.0);
        assertEquals("RJ14AB1001", reportService.getTopCustomersByCharges(5).get(0).registrationNumber());
        assertFalse(reportService.getPeakHourEntryCounts().isEmpty());
        assertFalse(reportService.getRecentAuditLogs(10).isEmpty());
    }

    private Object attemptPark(CountDownLatch ready, CountDownLatch go, String reg, VehicleType type)
            throws InterruptedException {
        ready.countDown();
        go.await();
        try {
            return service.parkVehicle(reg, type, "Contender");
        } catch (ParkingFullException | SlotUnavailableException e) {
            return e;
        } catch (Exception e) {
            return e;
        }
    }
}
