package com.smartparking.model;

import java.util.Objects;

/**
 * Represents a physical parking slot on a specific floor, with an optimistic locking version.
 */
public class ParkingSlot {

    private final int slotId;
    private final int floorNo;
    private final int slotNo;
    private final SlotType slotType;
    private SlotStatus status;
    private int version;

    public ParkingSlot(int slotId, int floorNo, int slotNo, SlotType slotType, SlotStatus status, int version) {
        this.slotId = slotId;
        this.floorNo = floorNo;
        this.slotNo = slotNo;
        this.slotType = Objects.requireNonNull(slotType, "slotType must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.version = version;
    }

    public int getSlotId() {
        return slotId;
    }

    public int getFloorNo() {
        return floorNo;
    }

    public int getSlotNo() {
        return slotNo;
    }

    public SlotType getSlotType() {
        return slotType;
    }

    public SlotStatus getStatus() {
        return status;
    }

    public void setStatus(SlotStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    /**
     * Human-readable slot identifier, e.g., {@code F1-S04}.
     */
    public String getSlotLabel() {
        return String.format("F%d-S%02d", floorNo, slotNo);
    }

    @Override
    public String toString() {
        return getSlotLabel() + " (" + slotType + ", " + status + ", v" + version + ")";
    }
}
