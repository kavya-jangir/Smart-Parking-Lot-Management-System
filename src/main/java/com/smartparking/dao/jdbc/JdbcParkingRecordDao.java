package com.smartparking.dao.jdbc;

import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.ParkingRecordDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingRecord;
import com.smartparking.model.VehicleType;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure JDBC implementation of {@link ParkingRecordDao}.
 */
public class JdbcParkingRecordDao implements ParkingRecordDao {

    private static final String BASE_SELECT =
            "SELECT pr.record_id, pr.ticket_code, pr.vehicle_id, v.registration_number, v.vehicle_type, " +
            "pr.slot_id, ps.floor_no, ps.slot_no, pr.entry_time, pr.exit_time, pr.billed_hours, pr.fee_amount, pr.is_active " +
            "FROM parking_record pr " +
            "JOIN vehicle v ON pr.vehicle_id = v.vehicle_id " +
            "JOIN parking_slot ps ON pr.slot_id = ps.slot_id ";

    private static final String SQL_INSERT =
            "INSERT INTO parking_record (ticket_code, vehicle_id, slot_id, entry_time, is_active) VALUES (?, ?, ?, ?, TRUE)";
    private static final String SQL_FIND_BY_ID = BASE_SELECT + "WHERE pr.record_id = ?";
    private static final String SQL_FIND_ACTIVE_BY_REG =
            BASE_SELECT + "WHERE v.registration_number = ? AND pr.is_active = TRUE";
    private static final String SQL_FIND_ACTIVE_BY_REG_FOR_UPDATE =
            BASE_SELECT + "WHERE v.registration_number = ? AND pr.is_active = TRUE FOR UPDATE";
    private static final String SQL_FIND_ALL_ACTIVE =
            BASE_SELECT + "WHERE pr.is_active = TRUE ORDER BY pr.entry_time ASC";
    private static final String SQL_FIND_HISTORY_BY_REG =
            BASE_SELECT + "WHERE v.registration_number = ? ORDER BY pr.entry_time DESC";
    private static final String SQL_FIND_ALL =
            BASE_SELECT + "ORDER BY pr.entry_time DESC";
    private static final String SQL_COMPLETE_EXIT =
            "UPDATE parking_record SET exit_time = ?, billed_hours = ?, fee_amount = ?, is_active = FALSE " +
            "WHERE record_id = ? AND is_active = TRUE";
    private static final String SQL_DELETE =
            "DELETE FROM parking_record WHERE record_id = ?";

    private final ConnectionPool pool;

    public JdbcParkingRecordDao(ConnectionPool pool) {
        this.pool = pool;
    }

    @Override
    public ParkingRecord insert(Connection conn, ParkingRecord record) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, record.getTicketCode());
            ps.setInt(2, record.getVehicleId());
            ps.setInt(3, record.getSlotId());
            ps.setTimestamp(4, Timestamp.valueOf(record.getEntryTime()));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedId = keys.getLong(1);
                    return new ParkingRecord(
                            generatedId,
                            record.getTicketCode(),
                            record.getVehicleId(),
                            record.getRegistrationNumber(),
                            record.getVehicleType(),
                            record.getSlotId(),
                            record.getFloorNo(),
                            record.getSlotNo(),
                            record.getEntryTime(),
                            null,
                            null,
                            null,
                            true
                    );
                }
                throw new SQLException("Failed to retrieve generated record_id.");
            }
        }
    }

    @Override
    public Optional<ParkingRecord> findById(long recordId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_ID)) {
            ps.setLong(1, recordId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<ParkingRecord> findActiveByRegistrationNumber(Connection conn, String registrationNumber)
            throws SQLException {
        return findSingleByString(conn, SQL_FIND_ACTIVE_BY_REG, registrationNumber);
    }

    @Override
    public Optional<ParkingRecord> findActiveByRegistrationNumberForUpdate(Connection conn, String registrationNumber)
            throws SQLException {
        return findSingleByString(conn, SQL_FIND_ACTIVE_BY_REG_FOR_UPDATE, registrationNumber);
    }

    @Override
    public Optional<ParkingRecord> findActiveByRegistrationNumber(String registrationNumber)
            throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection()) {
            return findActiveByRegistrationNumber(conn, registrationNumber);
        }
    }

    @Override
    public List<ParkingRecord> findAllActive() throws DatabaseConnectionException, SQLException {
        return queryList(SQL_FIND_ALL_ACTIVE, null);
    }

    @Override
    public List<ParkingRecord> findHistoryByRegistrationNumber(String registrationNumber)
            throws DatabaseConnectionException, SQLException {
        return queryList(SQL_FIND_HISTORY_BY_REG, registrationNumber);
    }

    @Override
    public List<ParkingRecord> findAll() throws DatabaseConnectionException, SQLException {
        return queryList(SQL_FIND_ALL, null);
    }

    @Override
    public boolean completeExit(Connection conn,
                                long recordId,
                                LocalDateTime exitTime,
                                int billedHours,
                                BigDecimal feeAmount) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_COMPLETE_EXIT)) {
            ps.setTimestamp(1, Timestamp.valueOf(exitTime));
            ps.setInt(2, billedHours);
            ps.setBigDecimal(3, feeAmount);
            ps.setLong(4, recordId);
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean deleteById(long recordId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DELETE)) {
            ps.setLong(1, recordId);
            return ps.executeUpdate() > 0;
        }
    }

    private Optional<ParkingRecord> findSingleByString(Connection conn, String sql, String param) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    private List<ParkingRecord> queryList(String sql, String param) throws DatabaseConnectionException, SQLException {
        List<ParkingRecord> records = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param != null) {
                ps.setString(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    records.add(mapRow(rs));
                }
            }
        }
        return records;
    }

    private ParkingRecord mapRow(ResultSet rs) throws SQLException {
        Timestamp exitTs = rs.getTimestamp("exit_time");
        int billedHoursRaw = rs.getInt("billed_hours");
        Integer billedHours = rs.wasNull() ? null : billedHoursRaw;
        return new ParkingRecord(
                rs.getLong("record_id"),
                rs.getString("ticket_code"),
                rs.getInt("vehicle_id"),
                rs.getString("registration_number"),
                VehicleType.valueOf(rs.getString("vehicle_type")),
                rs.getInt("slot_id"),
                rs.getInt("floor_no"),
                rs.getInt("slot_no"),
                rs.getTimestamp("entry_time").toLocalDateTime(),
                exitTs != null ? exitTs.toLocalDateTime() : null,
                billedHours,
                rs.getBigDecimal("fee_amount"),
                rs.getBoolean("is_active")
        );
    }
}
