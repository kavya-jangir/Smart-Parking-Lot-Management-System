package com.smartparking.dao.jdbc;

import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.ParkingRecordDao;
import com.smartparking.dao.PaymentDao;
import com.smartparking.dao.ReportDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pure JDBC implementation of {@link ReportDao} answering the 7 SQL challenges
 * and admin analytics queries.
 */
public class JdbcReportDao implements ReportDao {

    private static final String SQL_REVENUE_BY_TYPE =
            "SELECT v.vehicle_type, COALESCE(SUM(p.amount), 0.00) AS total_revenue, COUNT(p.payment_id) AS completed_trips " +
            "FROM vehicle v " +
            "JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id " +
            "JOIN payment p ON pr.record_id = p.record_id " +
            "WHERE p.payment_status = 'SUCCESS' " +
            "GROUP BY v.vehicle_type " +
            "ORDER BY total_revenue DESC";

    private static final String SQL_DAILY_REVENUE_BREAKDOWN =
            "SELECT DATE(p.paid_at) AS revenue_date, COALESCE(SUM(p.amount), 0.00) AS daily_revenue, COUNT(p.payment_id) AS payment_count " +
            "FROM payment p " +
            "WHERE p.payment_status = 'SUCCESS' " +
            "GROUP BY DATE(p.paid_at) " +
            "ORDER BY revenue_date DESC";

    private static final String SQL_MOST_FREQUENT_VEHICLE =
            "SELECT v.registration_number, v.vehicle_type, COUNT(pr.record_id) AS total_visits " +
            "FROM vehicle v " +
            "JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id " +
            "GROUP BY v.vehicle_id, v.registration_number, v.vehicle_type " +
            "ORDER BY total_visits DESC, v.registration_number ASC " +
            "LIMIT 1";

    private static final String SQL_NEVER_USED_SLOTS =
            "SELECT ps.slot_id, ps.floor_no, ps.slot_no, ps.slot_type, ps.status, ps.version " +
            "FROM parking_slot ps " +
            "LEFT JOIN parking_record pr ON ps.slot_id = pr.slot_id " +
            "WHERE pr.record_id IS NULL " +
            "ORDER BY ps.floor_no ASC, ps.slot_no ASC";

    private static final String SQL_AVG_DURATION_MINUTES =
            "SELECT COALESCE(ROUND(AVG(TIMESTAMPDIFF(SECOND, pr.entry_time, pr.exit_time) / 60.0), 2), 0.00) AS avg_minutes " +
            "FROM parking_record pr " +
            "WHERE pr.is_active = FALSE AND pr.exit_time IS NOT NULL";

    private static final String SQL_TOP_CUSTOMERS =
            "SELECT v.registration_number, v.vehicle_type, COALESCE(v.owner_name, 'N/A') AS owner_name, " +
            "COUNT(p.payment_id) AS paid_sessions, COALESCE(SUM(p.amount), 0.00) AS total_charges " +
            "FROM vehicle v " +
            "JOIN parking_record pr ON v.vehicle_id = pr.vehicle_id " +
            "JOIN payment p ON pr.record_id = p.record_id " +
            "WHERE p.payment_status = 'SUCCESS' " +
            "GROUP BY v.vehicle_id, v.registration_number, v.vehicle_type, v.owner_name " +
            "ORDER BY total_charges DESC, paid_sessions DESC " +
            "LIMIT ?";

    private static final String SQL_PEAK_HOURS =
            "SELECT HOUR(pr.entry_time) AS hour_of_day, COUNT(*) AS entry_count " +
            "FROM parking_record pr " +
            "GROUP BY HOUR(pr.entry_time) " +
            "ORDER BY entry_count DESC, hour_of_day ASC";

    private final ConnectionPool pool;
    private final ParkingRecordDao recordDao;
    private final PaymentDao paymentDao;

    public JdbcReportDao(ConnectionPool pool, ParkingRecordDao recordDao, PaymentDao paymentDao) {
        this.pool = pool;
        this.recordDao = recordDao;
        this.paymentDao = paymentDao;
    }

    @Override
    public List<ParkingRecord> getCurrentlyParkedVehicles() throws DatabaseConnectionException, SQLException {
        return recordDao.findAllActive();
    }

    @Override
    public Optional<VehicleTypeRevenue> getVehicleTypeWithHighestRevenue()
            throws DatabaseConnectionException, SQLException {
        List<VehicleTypeRevenue> rows = getRevenueByVehicleType();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public List<VehicleTypeRevenue> getRevenueByVehicleType() throws DatabaseConnectionException, SQLException {
        List<VehicleTypeRevenue> result = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_REVENUE_BY_TYPE);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new VehicleTypeRevenue(
                        rs.getString("vehicle_type"),
                        rs.getBigDecimal("total_revenue"),
                        rs.getLong("completed_trips")
                ));
            }
        }
        return result;
    }

    @Override
    public List<DailyRevenueRow> getDailyRevenueBreakdown() throws DatabaseConnectionException, SQLException {
        List<DailyRevenueRow> rows = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DAILY_REVENUE_BREAKDOWN);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rows.add(new DailyRevenueRow(
                        rs.getDate("revenue_date").toLocalDate(),
                        rs.getBigDecimal("daily_revenue"),
                        rs.getLong("payment_count")
                ));
            }
        }
        return rows;
    }

    @Override
    public Optional<VehicleFrequencyRow> getMostFrequentlyParkedVehicle()
            throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_MOST_FREQUENT_VEHICLE);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return Optional.of(new VehicleFrequencyRow(
                        rs.getString("registration_number"),
                        rs.getString("vehicle_type"),
                        rs.getLong("total_visits")
                ));
            }
            return Optional.empty();
        }
    }

    @Override
    public List<ParkingSlot> getNeverUsedSlots() throws DatabaseConnectionException, SQLException {
        List<ParkingSlot> slots = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_NEVER_USED_SLOTS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                slots.add(new ParkingSlot(
                        rs.getInt("slot_id"),
                        rs.getInt("floor_no"),
                        rs.getInt("slot_no"),
                        SlotType.valueOf(rs.getString("slot_type")),
                        SlotStatus.valueOf(rs.getString("status")),
                        rs.getInt("version")
                ));
            }
        }
        return slots;
    }

    @Override
    public double getAverageParkingDurationMinutes() throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_AVG_DURATION_MINUTES);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getDouble("avg_minutes") : 0.0;
        }
    }

    @Override
    public List<CustomerChargeRow> getTopCustomersByCharges(int limit)
            throws DatabaseConnectionException, SQLException {
        List<CustomerChargeRow> rows = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_TOP_CUSTOMERS)) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new CustomerChargeRow(
                            rs.getString("registration_number"),
                            rs.getString("vehicle_type"),
                            rs.getString("owner_name"),
                            rs.getLong("paid_sessions"),
                            rs.getBigDecimal("total_charges")
                    ));
                }
            }
        }
        return rows;
    }

    @Override
    public Map<Integer, Integer> getPeakHourEntryCounts() throws DatabaseConnectionException, SQLException {
        Map<Integer, Integer> map = new LinkedHashMap<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_PEAK_HOURS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getInt("hour_of_day"), rs.getInt("entry_count"));
            }
        }
        return map;
    }

    @Override
    public BigDecimal getRevenueForDate(LocalDate date) throws DatabaseConnectionException, SQLException {
        return paymentDao.getDailyRevenue(date);
    }
}
