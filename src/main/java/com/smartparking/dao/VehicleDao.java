package com.smartparking.dao;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.Vehicle;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Data access contract for {@link Vehicle} entities.
 */
public interface VehicleDao {

    Vehicle insert(Connection conn, Vehicle vehicle) throws SQLException;

    Vehicle insert(Vehicle vehicle) throws DatabaseConnectionException, SQLException;

    Optional<Vehicle> findById(int vehicleId) throws DatabaseConnectionException, SQLException;

    Optional<Vehicle> findByRegistrationNumber(Connection conn, String registrationNumber) throws SQLException;

    Optional<Vehicle> findByRegistrationNumber(String registrationNumber) throws DatabaseConnectionException, SQLException;

    List<Vehicle> findAll() throws DatabaseConnectionException, SQLException;

    boolean update(Vehicle vehicle) throws DatabaseConnectionException, SQLException;

    boolean deleteById(int vehicleId) throws DatabaseConnectionException, SQLException;
}
