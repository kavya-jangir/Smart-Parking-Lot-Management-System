package com.smartparking.dao.jdbc;

import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.AuditLogDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.AuditLog;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure JDBC implementation of {@link AuditLogDao}.
 */
public class JdbcAuditLogDao implements AuditLogDao {

    private static final String SQL_INSERT =
            "INSERT INTO audit_log (event_type, registration_number, slot_label, details, created_at) " +
            "VALUES (?, ?, ?, ?, ?)";
    private static final String SQL_FIND_RECENT =
            "SELECT log_id, event_type, registration_number, slot_label, details, created_at " +
            "FROM audit_log ORDER BY log_id DESC LIMIT ?";
    private static final String SQL_FIND_BY_REG =
            "SELECT log_id, event_type, registration_number, slot_label, details, created_at " +
            "FROM audit_log WHERE registration_number = ? ORDER BY log_id DESC";

    private final ConnectionPool pool;

    public JdbcAuditLogDao(ConnectionPool pool) {
        this.pool = pool;
    }

    @Override
    public void insert(Connection conn, AuditLog log) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT)) {
            ps.setString(1, log.getEventType());
            ps.setString(2, log.getRegistrationNumber());
            ps.setString(3, log.getSlotLabel());
            ps.setString(4, log.getDetails());
            LocalDateTime ts = log.getCreatedAt() != null ? log.getCreatedAt() : LocalDateTime.now();
            ps.setTimestamp(5, Timestamp.valueOf(ts));
            ps.executeUpdate();
        }
    }

    @Override
    public void insert(AuditLog log) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection()) {
            insert(conn, log);
        }
    }

    @Override
    public List<AuditLog> findRecent(int limit) throws DatabaseConnectionException, SQLException {
        List<AuditLog> logs = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_RECENT)) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    logs.add(mapRow(rs));
                }
            }
        }
        return logs;
    }

    @Override
    public List<AuditLog> findByRegistrationNumber(String registrationNumber)
            throws DatabaseConnectionException, SQLException {
        List<AuditLog> logs = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_REG)) {
            ps.setString(1, registrationNumber);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    logs.add(mapRow(rs));
                }
            }
        }
        return logs;
    }

    private AuditLog mapRow(ResultSet rs) throws SQLException {
        Timestamp ts = rs.getTimestamp("created_at");
        return new AuditLog(
                rs.getLong("log_id"),
                rs.getString("event_type"),
                rs.getString("registration_number"),
                rs.getString("slot_label"),
                rs.getString("details"),
                ts != null ? ts.toLocalDateTime() : null
        );
    }
}
