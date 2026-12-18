package com.smartparking.dao.jdbc;

import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.PaymentDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.Payment;
import com.smartparking.model.PaymentMode;
import com.smartparking.model.PaymentStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure JDBC implementation of {@link PaymentDao}.
 */
public class JdbcPaymentDao implements PaymentDao {

    private static final String SQL_INSERT =
            "INSERT INTO payment (record_id, amount, payment_mode, payment_status, transaction_ref, paid_at) " +
            "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String SQL_FIND_BY_ID =
            "SELECT payment_id, record_id, amount, payment_mode, payment_status, transaction_ref, paid_at " +
            "FROM payment WHERE payment_id = ?";
    private static final String SQL_FIND_BY_RECORD =
            "SELECT payment_id, record_id, amount, payment_mode, payment_status, transaction_ref, paid_at " +
            "FROM payment WHERE record_id = ?";
    private static final String SQL_FIND_ALL =
            "SELECT payment_id, record_id, amount, payment_mode, payment_status, transaction_ref, paid_at " +
            "FROM payment ORDER BY paid_at DESC";
    private static final String SQL_UPDATE_STATUS =
            "UPDATE payment SET payment_status = ? WHERE payment_id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM payment WHERE payment_id = ?";
    private static final String SQL_DAILY_REVENUE =
            "SELECT COALESCE(SUM(amount), 0.00) FROM payment " +
            "WHERE payment_status = 'SUCCESS' AND paid_at >= ? AND paid_at < ?";

    private final ConnectionPool pool;

    public JdbcPaymentDao(ConnectionPool pool) {
        this.pool = pool;
    }

    @Override
    public Payment insert(Connection conn, Payment payment) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, payment.getRecordId());
            ps.setBigDecimal(2, payment.getAmount());
            ps.setString(3, payment.getPaymentMode().name());
            ps.setString(4, payment.getPaymentStatus().name());
            ps.setString(5, payment.getTransactionRef());
            ps.setTimestamp(6, Timestamp.valueOf(payment.getPaidAt()));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Payment(
                            keys.getLong(1),
                            payment.getRecordId(),
                            payment.getAmount(),
                            payment.getPaymentMode(),
                            payment.getPaymentStatus(),
                            payment.getTransactionRef(),
                            payment.getPaidAt()
                    );
                }
                throw new SQLException("Failed to retrieve generated payment_id.");
            }
        }
    }

    @Override
    public Optional<Payment> findById(long paymentId) throws DatabaseConnectionException, SQLException {
        return findSingle(SQL_FIND_BY_ID, paymentId);
    }

    @Override
    public Optional<Payment> findByRecordId(long recordId) throws DatabaseConnectionException, SQLException {
        return findSingle(SQL_FIND_BY_RECORD, recordId);
    }

    @Override
    public List<Payment> findAll() throws DatabaseConnectionException, SQLException {
        List<Payment> payments = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                payments.add(mapRow(rs));
            }
        }
        return payments;
    }

    @Override
    public boolean updateStatus(long paymentId, PaymentStatus status)
            throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE_STATUS)) {
            ps.setString(1, status.name());
            ps.setLong(2, paymentId);
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean deleteById(long paymentId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DELETE)) {
            ps.setLong(1, paymentId);
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public BigDecimal getDailyRevenue(LocalDate date) throws DatabaseConnectionException, SQLException {
        LocalDateTime startOfDay = date.atStartOfDay();
        LocalDateTime nextDay = date.plusDays(1).atStartOfDay();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DAILY_REVENUE)) {
            ps.setTimestamp(1, Timestamp.valueOf(startOfDay));
            ps.setTimestamp(2, Timestamp.valueOf(nextDay));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    private Optional<Payment> findSingle(String sql, long id) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    private Payment mapRow(ResultSet rs) throws SQLException {
        return new Payment(
                rs.getLong("payment_id"),
                rs.getLong("record_id"),
                rs.getBigDecimal("amount"),
                PaymentMode.valueOf(rs.getString("payment_mode")),
                PaymentStatus.valueOf(rs.getString("payment_status")),
                rs.getString("transaction_ref"),
                rs.getTimestamp("paid_at").toLocalDateTime()
        );
    }
}
