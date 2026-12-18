package com.smartparking.strategy;

import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;
import com.smartparking.model.VehicleType;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Strategy pattern contract for selecting an available parking slot.
 */
public interface SlotAllocationStrategy {

    String getName();

    /**
     * Defines compatible slot types in priority order for each vehicle type:
     * <ul>
     *     <li>BIKE: SMALL (bike-friendly) -> MEDIUM -> LARGE</li>
     *     <li>CAR: MEDIUM -> LARGE</li>
     *     <li>SUV: LARGE only</li>
     * </ul>
     */
    default List<SlotType> getPreferredSlotTypes(VehicleType vehicleType) {
        return switch (vehicleType) {
            case BIKE -> List.of(SlotType.SMALL, SlotType.MEDIUM, SlotType.LARGE);
            case CAR -> List.of(SlotType.MEDIUM, SlotType.LARGE);
            case SUV -> List.of(SlotType.LARGE);
        };
    }

    /**
     * Selects and row-locks an available compatible slot inside an active JDBC transaction.
     */
    Optional<ParkingSlot> selectAndLockSlot(Connection conn, VehicleType vehicleType, ParkingSlotDao slotDao)
            throws SQLException;

    /**
     * Pure in-memory slot selection helper for cache previews and unit tests.
     */
    Optional<ParkingSlot> selectFromMemory(VehicleType vehicleType, Collection<ParkingSlot> allSlots);

    default boolean isAvailable(ParkingSlot slot, SlotType expectedType) {
        return slot.getStatus() == SlotStatus.AVAILABLE && slot.getSlotType() == expectedType;
    }
}
