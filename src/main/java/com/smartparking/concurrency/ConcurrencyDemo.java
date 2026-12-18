package com.smartparking.concurrency;

import com.smartparking.config.AppConfig;
import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.AuditLogDao;
import com.smartparking.dao.ParkingRecordDao;
import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.dao.PaymentDao;
import com.smartparking.dao.VehicleDao;
import com.smartparking.dao.jdbc.JdbcAuditLogDao;
import com.smartparking.dao.jdbc.JdbcParkingRecordDao;
import com.smartparking.dao.jdbc.JdbcParkingSlotDao;
import com.smartparking.dao.jdbc.JdbcPaymentDao;
import com.smartparking.dao.jdbc.JdbcVehicleDao;
import com.smartparking.exception.ParkingException;
import com.smartparking.exception.ParkingFullException;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.VehicleType;
import com.smartparking.service.ParkingLotService;
import com.smartparking.service.SimulatedPaymentGateway;
import com.smartparking.service.SlotSeederService;
import com.smartparking.strategy.NearestToEntranceStrategy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Demonstrates high-concurrency thread safety: 100 threads simultaneously race for the last
 * remaining parking slot using {@link CountDownLatch} and {@link ExecutorService}.
 * Guarantees exactly 1 winner and 99 {@link ParkingFullException} outcomes.
 */
public class ConcurrencyDemo {

    public static final int DEFAULT_CONTENDERS = 100;

    public record DemoResult(
            int totalThreads,
            int successCount,
            int parkingFullCount,
            int otherFailureCount,
            ParkingTicket winningTicket,
            long elapsedMillis,
            List<String> unexpectedErrors
    ) {
        public boolean passed() {
            return successCount == 1
                    && parkingFullCount == (totalThreads - 1)
                    && otherFailureCount == 0
                    && winningTicket != null;
        }
    }

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.loadDefault();
        try (ConnectionPool pool = new ConnectionPool(config)) {
            VehicleDao vehicleDao = new JdbcVehicleDao(pool);
            ParkingSlotDao slotDao = new JdbcParkingSlotDao(pool);
            ParkingRecordDao recordDao = new JdbcParkingRecordDao(pool);
            PaymentDao paymentDao = new JdbcPaymentDao(pool);
            AuditLogDao auditLogDao = new JdbcAuditLogDao(pool);

            SlotSeederService seeder = new SlotSeederService(slotDao);
            seeder.seedSlotsIfEmpty();

            ParkingLotService service = new ParkingLotService(
                    config,
                    pool,
                    vehicleDao,
                    slotDao,
                    recordDao,
                    paymentDao,
                    auditLogDao,
                    new SimulatedPaymentGateway(),
                    new NearestToEntranceStrategy(),
                    new SlotLockManager()
            );

            DemoResult result = runLastSlotRace(pool, service, DEFAULT_CONTENDERS, true);
            printSummary(result);
            if (!result.passed()) {
                throw new AssertionError("Concurrency demo failed invariant check!");
            }
        }
    }

    /**
     * Resets demo state so 59 of 60 slots are occupied (leaving 1 LARGE slot free), then launches
     * {@code threadCount} threads simultaneously to compete for that final slot.
     */
    public static DemoResult runLastSlotRace(ConnectionPool pool,
                                             ParkingLotService service,
                                             int threadCount,
                                             boolean cleanupAfterDemo)
            throws ParkingException, SQLException, InterruptedException {

        resetAllParkingState(pool);
        service.refreshCachesFromDb();

        // Fill 59 slots: 18 BIKE (SMALL), 24 CAR (MEDIUM), 17 SUV (LARGE) -> 1 LARGE slot left
        for (int i = 1; i <= 18; i++) {
            service.parkVehicle(String.format("DL01BK%04d", i), VehicleType.BIKE, "FillerBike-" + i);
        }
        for (int i = 1; i <= 24; i++) {
            service.parkVehicle(String.format("DL02CR%04d", i), VehicleType.CAR, "FillerCar-" + i);
        }
        for (int i = 1; i <= 17; i++) {
            service.parkVehicle(String.format("DL03SV%04d", i), VehicleType.SUV, "FillerSuv-" + i);
        }

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger fullCount = new AtomicInteger(0);
        AtomicInteger otherFailCount = new AtomicInteger(0);
        List<String> unexpectedErrors = java.util.Collections.synchronizedList(new ArrayList<>());
        List<Future<ParkingTicket>> futures = new ArrayList<>(threadCount);

        long startNanos = System.nanoTime();
        try {
            for (int i = 1; i <= threadCount; i++) {
                final String regNo = String.format("RJ14RC%04d", i);
                final String owner = "Racer-" + i;
                Callable<ParkingTicket> task = () -> {
                    readyLatch.countDown();
                    startLatch.await();
                    try {
                        ParkingTicket ticket = service.parkVehicle(regNo, VehicleType.SUV, owner);
                        successCount.incrementAndGet();
                        return ticket;
                    } catch (ParkingFullException pfe) {
                        fullCount.incrementAndGet();
                        return null;
                    } catch (Throwable t) {
                        otherFailCount.incrementAndGet();
                        unexpectedErrors.add(regNo + ": " + t.getClass().getSimpleName() + " - " + t.getMessage());
                        return null;
                    }
                };
                futures.add(executor.submit(task));
            }

            readyLatch.await();
            startLatch.countDown();

            ParkingTicket winner = null;
            for (Future<ParkingTicket> future : futures) {
                try {
                    ParkingTicket ticket = future.get();
                    if (ticket != null) {
                        winner = ticket;
                    }
                } catch (ExecutionException e) {
                    otherFailCount.incrementAndGet();
                    unexpectedErrors.add("ExecutionException: " + e.getCause());
                }
            }

            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            DemoResult result = new DemoResult(
                    threadCount,
                    successCount.get(),
                    fullCount.get(),
                    otherFailCount.get(),
                    winner,
                    elapsedMs,
                    List.copyOf(unexpectedErrors)
            );

            if (cleanupAfterDemo) {
                resetAllParkingState(pool);
                service.refreshCachesFromDb();
            }
            return result;
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    public static void printSummary(DemoResult result) {
        System.out.println("\n================ CONCURRENCY DEMO SUMMARY ================");
        System.out.println("Contending Threads        : " + result.totalThreads());
        System.out.println("Successful Bookings       : " + result.successCount() + " (expected: 1)");
        System.out.println("ParkingFullException      : " + result.parkingFullCount() + " (expected: " + (result.totalThreads() - 1) + ")");
        System.out.println("Unexpected Errors         : " + result.otherFailureCount() + " (expected: 0)");
        System.out.println("Elapsed Race Time         : " + result.elapsedMillis() + " ms");
        if (result.winningTicket() != null) {
            System.out.println("Winning Vehicle           : " + result.winningTicket().registrationNumber());
            System.out.println("Assigned Last Slot        : " + result.winningTicket().slotLabel()
                    + " (" + result.winningTicket().ticketCode() + ")");
        }
        if (!result.unexpectedErrors().isEmpty()) {
            System.out.println("Error Details             : " + result.unexpectedErrors());
        }
        System.out.println("Invariant Verified        : " + (result.passed() ? "PASS" : "FAIL"));
        System.out.println("==========================================================\n");
    }

    /**
     * Resets transactional tables while keeping the 60 seeded slots available for clean demo/test runs.
     */
    public static void resetAllParkingState(ConnectionPool pool) throws SQLException, com.smartparking.exception.DatabaseConnectionException {
        try (Connection conn = pool.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps1 = conn.prepareStatement("DELETE FROM payment");
                     PreparedStatement ps2 = conn.prepareStatement("DELETE FROM parking_record");
                     PreparedStatement ps3 = conn.prepareStatement("DELETE FROM vehicle");
                     PreparedStatement ps4 = conn.prepareStatement("DELETE FROM audit_log");
                     PreparedStatement ps5 = conn.prepareStatement("UPDATE parking_slot SET status = 'AVAILABLE', version = 0")) {
                    ps1.executeUpdate();
                    ps2.executeUpdate();
                    ps3.executeUpdate();
                    ps4.executeUpdate();
                    ps5.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
    }
}
