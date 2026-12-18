package com.smartparking.dao;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.Payment;
import com.smartparking.model.PaymentStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Data access contract for {@link Payment} entities.
 */
public interface PaymentDao {

    Payment insert(Connection conn, Payment payment) throws SQLException;

    Optional<Payment> findById(long paymentId) throws DatabaseConnectionException, SQLException;

    Optional<Payment> findByRecordId(long recordId) throws DatabaseConnectionException, SQLException;

    List<Payment> findAll() throws DatabaseConnectionException, SQLException;

    boolean updateStatus(long paymentId, PaymentStatus status) throws DatabaseConnectionException, SQLException;

    boolean deleteById(long paymentId) throws DatabaseConnectionException, SQLException;

    BigDecimal getDailyRevenue(LocalDate date) throws DatabaseConnectionException, SQLException;
}
