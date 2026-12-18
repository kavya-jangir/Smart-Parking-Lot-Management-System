package com.smartparking.ui;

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
import com.smartparking.exception.ParkingException;
import com.smartparking.model.AuditLog;
import com.smartparking.model.ExitReceipt;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.PaymentMode;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleType;
import com.smartparking.service.ParkingLotService;
import com.smartparking.service.ReportService;
import com.smartparking.service.SimulatedPaymentGateway;
import com.smartparking.service.SlotSeederService;
import com.smartparking.strategy.FloorBalancingStrategy;
import com.smartparking.strategy.NearestToEntranceStrategy;
import com.smartparking.util.ReceiptPrinter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/**
 * Menu-driven console interface for the Smart Parking Lot Management System.
 */
public class ConsoleApplication {

    private static final DateTimeFormatter DT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ConnectionPool pool;
    private final ParkingLotService parkingService;
    private final ReportService reportService;
    private final SimulatedPaymentGateway paymentGateway;
    private final Scanner scanner;

    public ConsoleApplication(ConnectionPool pool,
                              ParkingLotService parkingService,
                              ReportService reportService,
                              SimulatedPaymentGateway paymentGateway) {
        this.pool = pool;
        this.parkingService = parkingService;
        this.reportService = reportService;
        this.paymentGateway = paymentGateway;
        this.scanner = new Scanner(System.in);
    }

    public static void main(String[] args) {
        try {
            AppConfig config = AppConfig.loadDefault();
            try (ConnectionPool pool = new ConnectionPool(config)) {
                VehicleDao vehicleDao = new JdbcVehicleDao(pool);
                ParkingSlotDao slotDao = new JdbcParkingSlotDao(pool);
                ParkingRecordDao recordDao = new JdbcParkingRecordDao(pool);
                PaymentDao paymentDao = new JdbcPaymentDao(pool);
                AuditLogDao auditLogDao = new JdbcAuditLogDao(pool);
                ReportDao reportDao = new JdbcReportDao(pool, recordDao, paymentDao);

                SlotSeederService seeder = new SlotSeederService(slotDao);
                int seeded = seeder.seedSlotsIfEmpty();
                if (seeded > 0) {
                    System.out.println("Seeded " + seeded + " parking slots (3 floors x 20 slots) via JDBC batch.");
                }

                SimulatedPaymentGateway gateway = new SimulatedPaymentGateway();
                ParkingLotService parkingService = new ParkingLotService(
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
                parkingService.refreshCachesFromDb();

                ReportService reportService = new ReportService(reportDao, auditLogDao);
                new ConsoleApplication(pool, parkingService, reportService, gateway).runMenu();
            }
        } catch (Exception e) {
            System.err.println("Startup error: " + e.getMessage());
        }
    }

    public void runMenu() {
        boolean running = true;
        while (running) {
            printMainMenu();
            String choice = scanner.nextLine().trim();
            switch (choice) {
                case "1" -> handleParkVehicle();
                case "2" -> handleExitVehicle();
                case "3" -> handleRegisterVehicleOnly();
                case "4" -> handleCurrentlyParked();
                case "5" -> handleVehicleHistory();
                case "6" -> handleAsciiDashboard();
                case "7" -> handleSwitchStrategy();
                case "8" -> handleTogglePaymentFailure();
                case "9" -> handleReportsSubmenu();
                case "10" -> handleConcurrencyDemo();
                case "0" -> {
                    running = false;
                    System.out.println("Shutting down connection pool cleanly. Goodbye!");
                }
                default -> System.out.println("Invalid option. Please enter 0-10.");
            }
        }
    }

    private void printMainMenu() {
        System.out.println("\n================ SMART PARKING LOT SYSTEM ================");
        System.out.println("Strategy: " + parkingService.getAllocationStrategy().getName()
                + " | Gateway Force-Fail: " + (paymentGateway.isForceFailure() ? "ON" : "OFF")
                + " | Free Slots: " + parkingService.getLockManager().getAvailableCount() + "/60");
        System.out.println("----------------------------------------------------------");
        System.out.println(" 1. Vehicle Entry (Auto-assign Slot + Print Ticket)");
        System.out.println(" 2. Vehicle Exit (Fee + Payment + Atomic Slot Release)");
        System.out.println(" 3. Register Vehicle Only");
        System.out.println(" 4. Show Currently Parked Vehicles");
        System.out.println(" 5. Parking History by Registration Number");
        System.out.println(" 6. Live ASCII Floor Dashboard & Today's Revenue");
        System.out.println(" 7. Switch Slot Allocation Strategy");
        System.out.println(" 8. Toggle Simulated Payment Failure (Rollback Demo)");
        System.out.println(" 9. Reports & SQL Challenges Menu");
        System.out.println("10. Run 100-Thread Concurrency Demo (Last Slot Race)");
        System.out.println(" 0. Exit");
        System.out.print("Select option: ");
    }

    private void handleParkVehicle() {
        try {
            System.out.print("Enter Registration Number (e.g. RJ14AB1234): ");
            String regNo = scanner.nextLine();
            VehicleType type = promptVehicleType();
            System.out.print("Owner Name (optional, press Enter to skip): ");
            String owner = scanner.nextLine().trim();
            if (owner.isEmpty()) {
                owner = null;
            }
            ParkingTicket ticket = parkingService.parkVehicle(regNo, type, owner);
            System.out.println(ReceiptPrinter.formatTicket(ticket));
        } catch (ParkingException | IllegalArgumentException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    private void handleExitVehicle() {
        try {
            System.out.print("Enter Registration Number: ");
            String regNo = scanner.nextLine();
            PaymentMode mode = promptPaymentMode();
            boolean lostTicket = false;
            if (parkingService.getConfig().isLostTicketEnabled()) {
                System.out.print("Lost ticket? (y/N): ");
                lostTicket = "y".equalsIgnoreCase(scanner.nextLine().trim());
            }
            ExitReceipt receipt = parkingService.exitVehicle(
                    regNo,
                    mode,
                    java.time.LocalDateTime.now(),
                    lostTicket
            );
            System.out.println(ReceiptPrinter.formatReceipt(receipt));
        } catch (ParkingException | IllegalArgumentException e) {
            System.out.println("EXIT FAILED / ROLLED BACK: " + e.getMessage());
        }
    }

    private void handleRegisterVehicleOnly() {
        try {
            System.out.print("Enter Registration Number (e.g. RJ14AB1234): ");
            String regNo = scanner.nextLine();
            VehicleType type = promptVehicleType();
            System.out.print("Owner Name (optional): ");
            String owner = scanner.nextLine().trim();
            Vehicle vehicle = parkingService.registerVehicle(regNo, type, owner.isEmpty() ? null : owner);
            System.out.println("Registered: " + vehicle.getRegistrationNumber()
                    + " (" + vehicle.getVehicleType() + ", ID=" + vehicle.getVehicleId() + ")");
        } catch (ParkingException | IllegalArgumentException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    private void handleCurrentlyParked() {
        try {
            List<ParkingRecord> active = parkingService.getCurrentlyParkedVehicles();
            if (active.isEmpty()) {
                System.out.println("No vehicles are currently parked.");
                return;
            }
            System.out.println("\n--- Currently Parked Vehicles (" + active.size() + ") ---");
            for (ParkingRecord r : active) {
                System.out.printf("Ticket=%-16s | Reg=%-12s | Type=%-4s | Slot=%s | Entry=%s%n",
                        r.getTicketCode(), r.getRegistrationNumber(), r.getVehicleType(),
                        r.getSlotLabel(), DT_FORMAT.format(r.getEntryTime()));
            }
        } catch (ParkingException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    private void handleVehicleHistory() {
        try {
            System.out.print("Enter Registration Number: ");
            String regNo = scanner.nextLine();
            List<ParkingRecord> history = parkingService.getParkingHistoryByRegistration(regNo);
            if (history.isEmpty()) {
                System.out.println("No parking history found.");
                return;
            }
            System.out.println("\n--- Parking History ---");
            for (ParkingRecord r : history) {
                System.out.printf("Ticket=%-16s | Slot=%s | Entry=%s | Exit=%s | Hours=%s | Fee=%s | Active=%s%n",
                        r.getTicketCode(),
                        r.getSlotLabel(),
                        DT_FORMAT.format(r.getEntryTime()),
                        r.getExitTime() != null ? DT_FORMAT.format(r.getExitTime()) : "PARKED",
                        r.getBilledHours() != null ? r.getBilledHours() : "-",
                        r.getFeeAmount() != null ? "INR " + r.getFeeAmount() : "-",
                        r.isActive());
            }
        } catch (ParkingException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    private void handleAsciiDashboard() {
        try {
            List<ParkingSlot> slots = parkingService.getAllSlotsFromDb();
            BigDecimal revenue = parkingService.getDailyRevenue(LocalDate.now());
            System.out.print(ReceiptPrinter.formatAsciiDashboard(
                    slots, revenue, parkingService.getAllocationStrategy().getName()));
        } catch (ParkingException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    private void handleSwitchStrategy() {
        System.out.println("1. NearestToEntranceStrategy (Lowest floor & slot first)");
        System.out.println("2. FloorBalancingStrategy (Floor with most free slots first)");
        System.out.print("Choose strategy (1-2): ");
        String s = scanner.nextLine().trim();
        if ("1".equals(s)) {
            parkingService.setAllocationStrategy(new NearestToEntranceStrategy());
            System.out.println("Switched to NearestToEntranceStrategy.");
        } else if ("2".equals(s)) {
            parkingService.setAllocationStrategy(new FloorBalancingStrategy());
            System.out.println("Switched to FloorBalancingStrategy.");
        } else {
            System.out.println("Invalid strategy selection.");
        }
    }

    private void handleTogglePaymentFailure() {
        boolean next = !paymentGateway.isForceFailure();
        paymentGateway.setForceFailure(next);
        System.out.println("Simulated payment gateway forced failure is now: " + (next ? "ON" : "OFF"));
    }

    private void handleReportsSubmenu() {
        boolean back = false;
        while (!back) {
            System.out.println("\n--- REPORTS & SQL CHALLENGES ---");
            System.out.println("1. Currently Parked Vehicles");
            System.out.println("2. Vehicle Type with Highest Revenue");
            System.out.println("3. Total Daily Revenue Breakdown");
            System.out.println("4. Most Frequently Parked Vehicle");
            System.out.println("5. Slots Never Used");
            System.out.println("6. Average Parking Duration (minutes)");
            System.out.println("7. Top 5 Customers by Total Charges");
            System.out.println("8. Admin: Peak Hour Analysis & Revenue by Type");
            System.out.println("9. Admin: Recent Audit Logs");
            System.out.println("0. Back");
            System.out.print("Select report: ");
            String choice = scanner.nextLine().trim();
            try {
                switch (choice) {
                    case "1" -> handleCurrentlyParked();
                    case "2" -> reportService.getVehicleTypeWithHighestRevenue()
                            .ifPresentOrElse(
                                    r -> System.out.printf("Highest Revenue Type: %s | Revenue: INR %s | Trips: %d%n",
                                            r.vehicleType(), r.totalRevenue(), r.completedTrips()),
                                    () -> System.out.println("No completed paid sessions yet."));
                    case "3" -> {
                        System.out.println("Today's Revenue: INR " + reportService.getRevenueForDate(LocalDate.now()));
                        for (ReportDao.DailyRevenueRow row : reportService.getDailyRevenueBreakdown()) {
                            System.out.printf("Date: %s | Revenue: INR %s | Payments: %d%n",
                                    row.date(), row.totalRevenue(), row.paymentCount());
                        }
                    }
                    case "4" -> reportService.getMostFrequentlyParkedVehicle()
                            .ifPresentOrElse(
                                    r -> System.out.printf("Most Frequent: %s (%s) - %d visit(s)%n",
                                            r.registrationNumber(), r.vehicleType(), r.totalVisits()),
                                    () -> System.out.println("No parking records yet."));
                    case "5" -> {
                        List<ParkingSlot> unused = reportService.getNeverUsedSlots();
                        System.out.println("Never-used slots count: " + unused.size());
                        for (ParkingSlot s : unused) {
                            System.out.print(s.getSlotLabel() + " ");
                        }
                        System.out.println();
                    }
                    case "6" -> System.out.printf("Average Parking Duration: %.2f minutes%n",
                            reportService.getAverageParkingDurationMinutes());
                    case "7" -> {
                        List<ReportDao.CustomerChargeRow> top = reportService.getTopCustomersByCharges(5);
                        if (top.isEmpty()) {
                            System.out.println("No paid sessions yet.");
                        } else {
                            for (ReportDao.CustomerChargeRow c : top) {
                                System.out.printf("%-12s | %-4s | Owner=%-15s | Sessions=%d | Total=INR %s%n",
                                        c.registrationNumber(), c.vehicleType(), c.ownerName(),
                                        c.paidSessions(), c.totalCharges());
                            }
                        }
                    }
                    case "8" -> {
                        System.out.println("-- Revenue by Vehicle Type --");
                        for (ReportDao.VehicleTypeRevenue r : reportService.getRevenueByVehicleType()) {
                            System.out.printf("%-4s | Trips=%d | Revenue=INR %s%n",
                                    r.vehicleType(), r.completedTrips(), r.totalRevenue());
                        }
                        System.out.println("-- Peak Hour Entry Analysis --");
                        for (Map.Entry<Integer, Integer> e : reportService.getPeakHourEntryCounts().entrySet()) {
                            System.out.printf("Hour %02d:00 -> %d entries%n", e.getKey(), e.getValue());
                        }
                    }
                    case "9" -> {
                        for (AuditLog log : reportService.getRecentAuditLogs(15)) {
                            System.out.printf("[%s] %-22s | Reg=%-12s | Slot=%-7s | %s%n",
                                    DT_FORMAT.format(log.getCreatedAt()),
                                    log.getEventType(),
                                    log.getRegistrationNumber(),
                                    log.getSlotLabel(),
                                    log.getDetails());
                        }
                    }
                    case "0" -> back = true;
                    default -> System.out.println("Invalid report choice.");
                }
            } catch (ParkingException e) {
                System.out.println("Report error: " + e.getMessage());
            }
        }
    }

    private void handleConcurrencyDemo() {
        System.out.println("WARNING: This demo resets current parking records to simulate 59/60 occupied slots.");
        System.out.print("Proceed? (y/N): ");
        if (!"y".equalsIgnoreCase(scanner.nextLine().trim())) {
            System.out.println("Demo cancelled.");
            return;
        }
        try {
            ConcurrencyDemo.DemoResult result = ConcurrencyDemo.runLastSlotRace(
                    pool, parkingService, ConcurrencyDemo.DEFAULT_CONTENDERS, true);
            ConcurrencyDemo.printSummary(result);
        } catch (Exception e) {
            System.out.println("Concurrency demo failed: " + e.getMessage());
        }
    }

    private VehicleType promptVehicleType() {
        System.out.print("Vehicle Type (BIKE / CAR / SUV): ");
        String input = scanner.nextLine().trim().toUpperCase();
        return VehicleType.valueOf(input);
    }

    private PaymentMode promptPaymentMode() {
        System.out.print("Payment Mode (CASH / UPI / CARD): ");
        String input = scanner.nextLine().trim().toUpperCase();
        return PaymentMode.valueOf(input);
    }
}
