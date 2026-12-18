package com.smartparking.dao;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.ParkingSlot;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Analytical and SQL-challenge queries exposed to the reporting service and console UI.
 */
public interface ReportDao {

    List<ParkingRecord> getCurrentlyParkedVehicles() throws DatabaseConnectionException, SQLException;

    Optional<VehicleTypeRevenue> getVehicleTypeWithHighestRevenue() throws DatabaseConnectionException, SQLException;

    List<VehicleTypeRevenue> getRevenueByVehicleType() throws DatabaseConnectionException, SQLException;

    List<DailyRevenueRow> getDailyRevenueBreakdown() throws DatabaseConnectionException, SQLException;

    Optional<VehicleFrequencyRow> getMostFrequentlyParkedVehicle() throws DatabaseConnectionException, SQLException;

    List<ParkingSlot> getNeverUsedSlots() throws DatabaseConnectionException, SQLException;

    double getAverageParkingDurationMinutes() throws DatabaseConnectionException, SQLException;

    List<CustomerChargeRow> getTopCustomersByCharges(int limit) throws DatabaseConnectionException, SQLException;

    Map<Integer, Integer> getPeakHourEntryCounts() throws DatabaseConnectionException, SQLException;

    BigDecimal getRevenueForDate(LocalDate date) throws DatabaseConnectionException, SQLException;

    record VehicleTypeRevenue(String vehicleType, BigDecimal totalRevenue, long completedTrips) {
    }

    record DailyRevenueRow(LocalDate date, BigDecimal totalRevenue, long paymentCount) {
    }

    record VehicleFrequencyRow(String registrationNumber, String vehicleType, long totalVisits) {
    }

    record CustomerChargeRow(String registrationNumber, String vehicleType, String ownerName,
                             long paidSessions, BigDecimal totalCharges) {
    }
}
