package com.smartparking.dao.jdbc;

import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.VehicleDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.Vehicle;
import com.smartparking.model.VehicleType;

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
 * Pure JDBC implementation of {@link VehicleDao}.
 */
public class JdbcVehicleDao implements VehicleDao {

    private static final String SQL_INSERT =
            "INSERT INTO vehicle (registration_number, vehicle_type, owner_name) VALUES (?, ?, ?)";
    private static final String SQL_FIND_BY_ID =
            "SELECT vehicle_id, registration_number, vehicle_type, owner_name, created_at FROM vehicle WHERE vehicle_id = ?";
    private static final String SQL_FIND_BY_REG =
            "SELECT vehicle_id, registration_number, vehicle_type, owner_name, created_at FROM vehicle WHERE registration_number = ?";
    private static final String SQL_FIND_ALL =
            "SELECT vehicle_id, registration_number, vehicle_type, owner_name, created_at FROM vehicle ORDER BY vehicle_id ASC";
    private static final String SQL_UPDATE =
            "UPDATE vehicle SET vehicle_type = ?, owner_name = ? WHERE vehicle_id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM vehicle WHERE vehicle_id = ?";

    private final ConnectionPool pool;

    public JdbcVehicleDao(ConnectionPool pool) {
        this.pool = pool;
    }

    @Override
    public Vehicle insert(Connection conn, Vehicle vehicle) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, vehicle.getRegistrationNumber());
            ps.setString(2, vehicle.getVehicleType().name());
            ps.setString(3, vehicle.getOwnerName());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    return Vehicle.of(
                            id,
                            vehicle.getRegistrationNumber(),
                            vehicle.getVehicleType(),
                            vehicle.getOwnerName(),
                            LocalDateTime.now()
                    );
                }
                throw new SQLException("Failed to retrieve generated vehicle_id.");
            }
        }
    }

    @Override
    public Vehicle insert(Vehicle vehicle) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection()) {
            return insert(conn, vehicle);
        }
    }

    @Override
    public Optional<Vehicle> findById(int vehicleId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_ID)) {
            ps.setInt(1, vehicleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<Vehicle> findByRegistrationNumber(Connection conn, String registrationNumber) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_REG)) {
            ps.setString(1, registrationNumber);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<Vehicle> findByRegistrationNumber(String registrationNumber)
            throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection()) {
            return findByRegistrationNumber(conn, registrationNumber);
        }
    }

    @Override
    public List<Vehicle> findAll() throws DatabaseConnectionException, SQLException {
        List<Vehicle> list = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    @Override
    public boolean update(Vehicle vehicle) throws DatabaseConnectionException, SQLException {
        if (vehicle.getVehicleId() == null) {
            throw new IllegalArgumentException("vehicleId is required for update.");
        }
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE)) {
            ps.setString(1, vehicle.getVehicleType().name());
            ps.setString(2, vehicle.getOwnerName());
            ps.setInt(3, vehicle.getVehicleId());
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean deleteById(int vehicleId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DELETE)) {
            ps.setInt(1, vehicleId);
            return ps.executeUpdate() > 0;
        }
    }

    private Vehicle mapRow(ResultSet rs) throws SQLException {
        Timestamp createdTs = rs.getTimestamp("created_at");
        return Vehicle.of(
                rs.getInt("vehicle_id"),
                rs.getString("registration_number"),
                VehicleType.valueOf(rs.getString("vehicle_type")),
                rs.getString("owner_name"),
                createdTs != null ? createdTs.toLocalDateTime() : null
        );
    }
}
