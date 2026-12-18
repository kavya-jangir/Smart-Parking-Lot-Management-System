package com.smartparking.dao.jdbc;

import com.smartparking.config.ConnectionPool;
import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure JDBC implementation of {@link ParkingSlotDao} with batch seeding,
 * {@code FOR UPDATE SKIP LOCKED} pessimistic locking, and optimistic version checks.
 */
public class JdbcParkingSlotDao implements ParkingSlotDao {

    private static final String SQL_INSERT =
            "INSERT INTO parking_slot (floor_no, slot_no, slot_type, status, version) VALUES (?, ?, ?, ?, ?)";
    private static final String SQL_INSERT_IGNORE_BATCH =
            "INSERT IGNORE INTO parking_slot (floor_no, slot_no, slot_type, status, version) VALUES (?, ?, ?, ?, ?)";
    private static final String SQL_FIND_BY_ID =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version FROM parking_slot WHERE slot_id = ?";
    private static final String SQL_FIND_BY_FLOOR_SLOT =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version FROM parking_slot WHERE floor_no = ? AND slot_no = ?";
    private static final String SQL_FIND_ALL =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version FROM parking_slot ORDER BY floor_no ASC, slot_no ASC";
    private static final String SQL_FIND_BY_STATUS =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version FROM parking_slot WHERE status = ? ORDER BY floor_no ASC, slot_no ASC";
    private static final String SQL_FIND_LOCK_AVAILABLE =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version " +
            "FROM parking_slot WHERE status = 'AVAILABLE' AND slot_type = ? " +
            "ORDER BY floor_no ASC, slot_no ASC LIMIT 1 FOR UPDATE SKIP LOCKED";
    private static final String SQL_FIND_LOCK_AVAILABLE_ON_FLOOR =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version " +
            "FROM parking_slot WHERE status = 'AVAILABLE' AND slot_type = ? AND floor_no = ? " +
            "ORDER BY slot_no ASC LIMIT 1 FOR UPDATE SKIP LOCKED";
    private static final String SQL_FLOORS_BY_FREE_COUNT =
            "SELECT floor_no FROM parking_slot WHERE status = 'AVAILABLE' AND slot_type = ? " +
            "GROUP BY floor_no ORDER BY COUNT(*) DESC, floor_no ASC";
    private static final String SQL_LOCK_BY_ID =
            "SELECT slot_id, floor_no, slot_no, slot_type, status, version FROM parking_slot WHERE slot_id = ? FOR UPDATE";
    private static final String SQL_UPDATE_STATUS_VERSION =
            "UPDATE parking_slot SET status = ?, version = version + 1 WHERE slot_id = ? AND version = ?";
    private static final String SQL_UPDATE =
            "UPDATE parking_slot SET floor_no = ?, slot_no = ?, slot_type = ?, status = ?, version = version + 1 WHERE slot_id = ?";
    private static final String SQL_DELETE =
            "DELETE FROM parking_slot WHERE slot_id = ?";
    private static final String SQL_COUNT_ALL =
            "SELECT COUNT(*) FROM parking_slot";

    private final ConnectionPool pool;

    public JdbcParkingSlotDao(ConnectionPool pool) {
        this.pool = pool;
    }

    @Override
    public ParkingSlot insert(ParkingSlot slot) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, slot.getFloorNo());
            ps.setInt(2, slot.getSlotNo());
            ps.setString(3, slot.getSlotType().name());
            ps.setString(4, slot.getStatus().name());
            ps.setInt(5, slot.getVersion());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new ParkingSlot(
                            keys.getInt(1),
                            slot.getFloorNo(),
                            slot.getSlotNo(),
                            slot.getSlotType(),
                            slot.getStatus(),
                            slot.getVersion()
                    );
                }
                throw new SQLException("Failed to retrieve generated slot_id.");
            }
        }
    }

    @Override
    public int[] insertBatch(List<ParkingSlot> slots) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            try {
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT_IGNORE_BATCH)) {
                    for (ParkingSlot slot : slots) {
                        ps.setInt(1, slot.getFloorNo());
                        ps.setInt(2, slot.getSlotNo());
                        ps.setString(3, slot.getSlotType().name());
                        ps.setString(4, slot.getStatus().name());
                        ps.setInt(5, slot.getVersion());
                        ps.addBatch();
                    }
                    int[] counts = ps.executeBatch();
                    conn.commit();
                    return counts;
                }
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
    }

    @Override
    public Optional<ParkingSlot> findById(Connection conn, int slotId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_ID)) {
            ps.setInt(1, slotId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<ParkingSlot> findById(int slotId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection()) {
            return findById(conn, slotId);
        }
    }

    @Override
    public Optional<ParkingSlot> findByFloorAndSlot(int floorNo, int slotNo)
            throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_FLOOR_SLOT)) {
            ps.setInt(1, floorNo);
            ps.setInt(2, slotNo);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public List<ParkingSlot> findAll() throws DatabaseConnectionException, SQLException {
        return queryList(SQL_FIND_ALL, null);
    }

    @Override
    public List<ParkingSlot> findByStatus(SlotStatus status) throws DatabaseConnectionException, SQLException {
        return queryList(SQL_FIND_BY_STATUS, status.name());
    }

    @Override
    public Optional<ParkingSlot> findAndLockAvailableSlot(Connection conn, SlotType slotType) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_FIND_LOCK_AVAILABLE)) {
            ps.setString(1, slotType.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<ParkingSlot> findAndLockAvailableSlotOnFloor(Connection conn, SlotType slotType, int floorNo)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_FIND_LOCK_AVAILABLE_ON_FLOOR)) {
            ps.setString(1, slotType.name());
            ps.setInt(2, floorNo);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public List<Integer> findFloorsOrderedByFreeSlots(Connection conn, SlotType slotType) throws SQLException {
        List<Integer> floors = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(SQL_FLOORS_BY_FREE_COUNT)) {
            ps.setString(1, slotType.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    floors.add(rs.getInt("floor_no"));
                }
            }
        }
        return floors;
    }

    @Override
    public Optional<ParkingSlot> lockSlotByIdForUpdate(Connection conn, int slotId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_LOCK_BY_ID)) {
            ps.setInt(1, slotId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public boolean updateStatusWithVersion(Connection conn, int slotId, SlotStatus newStatus, int expectedVersion)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SQL_UPDATE_STATUS_VERSION)) {
            ps.setString(1, newStatus.name());
            ps.setInt(2, slotId);
            ps.setInt(3, expectedVersion);
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean update(ParkingSlot slot) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE)) {
            ps.setInt(1, slot.getFloorNo());
            ps.setInt(2, slot.getSlotNo());
            ps.setString(3, slot.getSlotType().name());
            ps.setString(4, slot.getStatus().name());
            ps.setInt(5, slot.getSlotId());
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean deleteById(int slotId) throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DELETE)) {
            ps.setInt(1, slotId);
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public int countAll() throws DatabaseConnectionException, SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_COUNT_ALL);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private List<ParkingSlot> queryList(String sql, String statusParam) throws DatabaseConnectionException, SQLException {
        List<ParkingSlot> slots = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (statusParam != null) {
                ps.setString(1, statusParam);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    slots.add(mapRow(rs));
                }
            }
        }
        return slots;
    }

    private ParkingSlot mapRow(ResultSet rs) throws SQLException {
        return new ParkingSlot(
                rs.getInt("slot_id"),
                rs.getInt("floor_no"),
                rs.getInt("slot_no"),
                SlotType.valueOf(rs.getString("slot_type")),
                SlotStatus.valueOf(rs.getString("status")),
                rs.getInt("version")
        );
    }
}
