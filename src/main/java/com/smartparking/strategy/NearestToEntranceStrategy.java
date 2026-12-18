package com.smartparking.strategy;

import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotType;
import com.smartparking.model.VehicleType;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/**
 * Allocates the compatible slot closest to the mall entrance (lowest floor, then lowest slot number).
 */
public class NearestToEntranceStrategy implements SlotAllocationStrategy {

    private static final Comparator<ParkingSlot> ENTRANCE_ORDER =
            Comparator.comparingInt(ParkingSlot::getFloorNo).thenComparingInt(ParkingSlot::getSlotNo);

    @Override
    public String getName() {
        return "NearestToEntrance";
    }

    @Override
    public Optional<ParkingSlot> selectAndLockSlot(Connection conn, VehicleType vehicleType, ParkingSlotDao slotDao)
            throws SQLException {
        for (SlotType candidateType : getPreferredSlotTypes(vehicleType)) {
            Optional<ParkingSlot> locked = slotDao.findAndLockAvailableSlot(conn, candidateType);
            if (locked.isPresent()) {
                return locked;
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<ParkingSlot> selectFromMemory(VehicleType vehicleType, Collection<ParkingSlot> allSlots) {
        for (SlotType candidateType : getPreferredSlotTypes(vehicleType)) {
            Optional<ParkingSlot> match = allSlots.stream()
                    .filter(slot -> isAvailable(slot, candidateType))
                    .min(ENTRANCE_ORDER);
            if (match.isPresent()) {
                return match;
            }
        }
        return Optional.empty();
    }
}
