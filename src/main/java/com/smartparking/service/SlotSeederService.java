package com.smartparking.service;

import com.smartparking.dao.ParkingSlotDao;
import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Seeds the 3 floors x 20 slots = 60 slots into MySQL using JDBC batch processing.
 */
public class SlotSeederService {

    public static final int FLOORS = 3;
    public static final int SLOTS_PER_FLOOR = 20;
    public static final int TOTAL_CAPACITY = FLOORS * SLOTS_PER_FLOOR;

    private final ParkingSlotDao slotDao;

    public SlotSeederService(ParkingSlotDao slotDao) {
        this.slotDao = slotDao;
    }

    /**
     * Seeds all 60 slots idempotently using a single JDBC batch transaction.
     *
     * @return number of slots inserted (or 0 if already seeded)
     */
    public int seedSlotsIfEmpty() throws DatabaseConnectionException {
        try {
            if (slotDao.countAll() >= TOTAL_CAPACITY) {
                return 0;
            }
            List<ParkingSlot> batch = buildDefaultMallLayout();
            int[] results = slotDao.insertBatch(batch);
            int inserted = 0;
            for (int r : results) {
                if (r > 0) {
                    inserted += r;
                }
            }
            return inserted;
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Failed to seed parking slots via batch insert: " + e.getMessage(), e);
        }
    }

    /**
     * Generates the 60-slot layout:
     * <ul>
     *     <li>Slots 1-6 per floor: SMALL (18 total)</li>
     *     <li>Slots 7-14 per floor: MEDIUM (24 total)</li>
     *     <li>Slots 15-20 per floor: LARGE (18 total)</li>
     * </ul>
     */
    public static List<ParkingSlot> buildDefaultMallLayout() {
        List<ParkingSlot> slots = new ArrayList<>(TOTAL_CAPACITY);
        for (int floor = 1; floor <= FLOORS; floor++) {
            for (int slotNo = 1; slotNo <= SLOTS_PER_FLOOR; slotNo++) {
                SlotType type;
                if (slotNo <= 6) {
                    type = SlotType.SMALL;
                } else if (slotNo <= 14) {
                    type = SlotType.MEDIUM;
                } else {
                    type = SlotType.LARGE;
                }
                slots.add(new ParkingSlot(0, floor, slotNo, type, SlotStatus.AVAILABLE, 0));
            }
        }
        return slots;
    }
}
