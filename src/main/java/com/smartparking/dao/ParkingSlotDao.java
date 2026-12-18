package com.smartparking.dao;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Data access contract for {@link ParkingSlot} entities, including row-level locking
 * and optimistic concurrency updates.
 */
public interface ParkingSlotDao {

    ParkingSlot insert(ParkingSlot slot) throws DatabaseConnectionException, SQLException;

    int[] insertBatch(List<ParkingSlot> slots) throws DatabaseConnectionException, SQLException;

    Optional<ParkingSlot> findById(Connection conn, int slotId) throws SQLException;

    Optional<ParkingSlot> findById(int slotId) throws DatabaseConnectionException, SQLException;

    Optional<ParkingSlot> findByFloorAndSlot(int floorNo, int slotNo) throws DatabaseConnectionException, SQLException;

    List<ParkingSlot> findAll() throws DatabaseConnectionException, SQLException;

    List<ParkingSlot> findByStatus(SlotStatus status) throws DatabaseConnectionException, SQLException;

    Optional<ParkingSlot> findAndLockAvailableSlot(Connection conn, SlotType slotType) throws SQLException;

    Optional<ParkingSlot> findAndLockAvailableSlotOnFloor(Connection conn, SlotType slotType, int floorNo) throws SQLException;

    List<Integer> findFloorsOrderedByFreeSlots(Connection conn, SlotType slotType) throws SQLException;

    Optional<ParkingSlot> lockSlotByIdForUpdate(Connection conn, int slotId) throws SQLException;

    boolean updateStatusWithVersion(Connection conn, int slotId, SlotStatus newStatus, int expectedVersion)
            throws SQLException;

    boolean update(ParkingSlot slot) throws DatabaseConnectionException, SQLException;

    boolean deleteById(int slotId) throws DatabaseConnectionException, SQLException;

    int countAll() throws DatabaseConnectionException, SQLException;
}
