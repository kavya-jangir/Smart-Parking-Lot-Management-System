package com.smartparking.service;

import com.smartparking.dao.AuditLogDao;
import com.smartparking.dao.ReportDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.AuditLog;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.ParkingSlot;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Service exposing all 7 SQL challenge reports, admin analytics, and audit logs.
 */
public class ReportService {

    private final ReportDao reportDao;
    private final AuditLogDao auditLogDao;

    public ReportService(ReportDao reportDao, AuditLogDao auditLogDao) {
        this.reportDao = reportDao;
        this.auditLogDao = auditLogDao;
    }

    public List<ParkingRecord> getCurrentlyParkedVehicles() throws DatabaseConnectionException {
        try {
            return reportDao.getCurrentlyParkedVehicles();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch currently parked vehicles.", e);
        }
    }

    public Optional<ReportDao.VehicleTypeRevenue> getVehicleTypeWithHighestRevenue()
            throws DatabaseConnectionException {
        try {
            return reportDao.getVehicleTypeWithHighestRevenue();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to compute highest revenue vehicle type.", e);
        }
    }

    public List<ReportDao.VehicleTypeRevenue> getRevenueByVehicleType() throws DatabaseConnectionException {
        try {
            return reportDao.getRevenueByVehicleType();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch revenue by vehicle type.", e);
        }
    }

    public List<ReportDao.DailyRevenueRow> getDailyRevenueBreakdown() throws DatabaseConnectionException {
        try {
            return reportDao.getDailyRevenueBreakdown();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch daily revenue breakdown.", e);
        }
    }

    public Optional<ReportDao.VehicleFrequencyRow> getMostFrequentlyParkedVehicle()
            throws DatabaseConnectionException {
        try {
            return reportDao.getMostFrequentlyParkedVehicle();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch most frequently parked vehicle.", e);
        }
    }

    public List<ParkingSlot> getNeverUsedSlots() throws DatabaseConnectionException {
        try {
            return reportDao.getNeverUsedSlots();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch never-used slots.", e);
        }
    }

    public double getAverageParkingDurationMinutes() throws DatabaseConnectionException {
        try {
            return reportDao.getAverageParkingDurationMinutes();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch average parking duration.", e);
        }
    }

    public List<ReportDao.CustomerChargeRow> getTopCustomersByCharges(int limit) throws DatabaseConnectionException {
        try {
            return reportDao.getTopCustomersByCharges(limit);
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch top customers.", e);
        }
    }

    public Map<Integer, Integer> getPeakHourEntryCounts() throws DatabaseConnectionException {
        try {
            return reportDao.getPeakHourEntryCounts();
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch peak hour analysis.", e);
        }
    }

    public BigDecimal getRevenueForDate(LocalDate date) throws DatabaseConnectionException {
        try {
            return reportDao.getRevenueForDate(date);
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch daily revenue for " + date, e);
        }
    }

    public List<AuditLog> getRecentAuditLogs(int limit) throws DatabaseConnectionException {
        try {
            return auditLogDao.findRecent(limit);
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to fetch recent audit logs.", e);
        }
    }
}
