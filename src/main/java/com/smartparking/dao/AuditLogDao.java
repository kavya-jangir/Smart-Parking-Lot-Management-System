package com.smartparking.dao;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.AuditLog;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Data access contract for {@link AuditLog} entries.
 */
public interface AuditLogDao {

    void insert(Connection conn, AuditLog log) throws SQLException;

    void insert(AuditLog log) throws DatabaseConnectionException, SQLException;

    List<AuditLog> findRecent(int limit) throws DatabaseConnectionException, SQLException;

    List<AuditLog> findByRegistrationNumber(String registrationNumber) throws DatabaseConnectionException, SQLException;
}
