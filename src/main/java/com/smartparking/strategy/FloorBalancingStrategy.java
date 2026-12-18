package com.smartparking.strategy;

import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;
import com.smartparking.model.VehicleType;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Allocates slots from the floor that currently has the highest number of free compatible slots,
 * balancing traffic evenly across all 3 floors.
 */
public class FloorBalancingStrategy implements SlotAllocationStrategy {

    @Override
    public String getName() {
        return "FloorBalancing";
    }

    @Override
    public Optional<ParkingSlot> selectAndLockSlot(Connection conn, VehicleType vehicleType, ParkingSlotDao slotDao)
            throws SQLException {
        for (SlotType candidateType : getPreferredSlotTypes(vehicleType)) {
            List<Integer> rankedFloors = slotDao.findFloorsOrderedByFreeSlots(conn, candidateType);
            for (int floorNo : rankedFloors) {
                Optional<ParkingSlot> locked = slotDao.findAndLockAvailableSlotOnFloor(conn, candidateType, floorNo);
                if (locked.isPresent()) {
                    return locked;
                }
            }
            // Fallback across any remaining floors in case ranked floor filled mid-race
            Optional<ParkingSlot> fallback = slotDao.findAndLockAvailableSlot(conn, candidateType);
            if (fallback.isPresent()) {
                return fallback;
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<ParkingSlot> selectFromMemory(VehicleType vehicleType, Collection<ParkingSlot> allSlots) {
        Map<Integer, Long> freePerFloor = allSlots.stream()
                .filter(s -> s.getStatus() == SlotStatus.AVAILABLE)
                .collect(Collectors.groupingBy(ParkingSlot::getFloorNo, Collectors.counting()));

        for (SlotType candidateType : getPreferredSlotTypes(vehicleType)) {
            Optional<ParkingSlot> match = allSlots.stream()
                    .filter(slot -> isAvailable(slot, candidateType))
                    .min(Comparator
                            .<ParkingSlot>comparingLong(s -> -freePerFloor.getOrDefault(s.getFloorNo(), 0L))
                            .thenComparingInt(ParkingSlot::getFloorNo)
                            .thenComparingInt(ParkingSlot::getSlotNo));
            if (match.isPresent()) {
                return match;
            }
        }
        return Optional.empty();
    }
}
