package com.smartparking.dao;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingRecord;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Data access contract for {@link ParkingRecord} lifecycle operations.
 */
public interface ParkingRecordDao {

    ParkingRecord insert(Connection conn, ParkingRecord record) throws SQLException;

    Optional<ParkingRecord> findById(long recordId) throws DatabaseConnectionException, SQLException;

    Optional<ParkingRecord> findActiveByRegistrationNumber(Connection conn, String registrationNumber)
            throws SQLException;

    Optional<ParkingRecord> findActiveByRegistrationNumberForUpdate(Connection conn, String registrationNumber)
            throws SQLException;

    Optional<ParkingRecord> findActiveByRegistrationNumber(String registrationNumber)
            throws DatabaseConnectionException, SQLException;

    List<ParkingRecord> findAllActive() throws DatabaseConnectionException, SQLException;

    List<ParkingRecord> findHistoryByRegistrationNumber(String registrationNumber)
            throws DatabaseConnectionException, SQLException;

    List<ParkingRecord> findAll() throws DatabaseConnectionException, SQLException;

    boolean completeExit(Connection conn,
                         long recordId,
                         LocalDateTime exitTime,
                         int billedHours,
                         BigDecimal feeAmount) throws SQLException;

    boolean deleteById(long recordId) throws DatabaseConnectionException, SQLException;
}
