package com.smartparking.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Represents a single parking visit from entry to exit.
 */
public class ParkingRecord {

    private final long recordId;
    private final String ticketCode;
    private final int vehicleId;
    private final String registrationNumber;
    private final VehicleType vehicleType;
    private final int slotId;
    private final int floorNo;
    private final int slotNo;
    private final LocalDateTime entryTime;
    private final LocalDateTime exitTime;
    private final Integer billedHours;
    private final BigDecimal feeAmount;
    private final boolean active;

    public ParkingRecord(long recordId,
                         String ticketCode,
                         int vehicleId,
                         String registrationNumber,
                         VehicleType vehicleType,
                         int slotId,
                         int floorNo,
                         int slotNo,
                         LocalDateTime entryTime,
                         LocalDateTime exitTime,
                         Integer billedHours,
                         BigDecimal feeAmount,
                         boolean active) {
        this.recordId = recordId;
        this.ticketCode = Objects.requireNonNull(ticketCode, "ticketCode must not be null");
        this.vehicleId = vehicleId;
        this.registrationNumber = registrationNumber;
        this.vehicleType = vehicleType;
        this.slotId = slotId;
        this.floorNo = floorNo;
        this.slotNo = slotNo;
        this.entryTime = Objects.requireNonNull(entryTime, "entryTime must not be null");
        this.exitTime = exitTime;
        this.billedHours = billedHours;
        this.feeAmount = feeAmount;
        this.active = active;
    }

    public long getRecordId() {
        return recordId;
    }

    public String getTicketCode() {
        return ticketCode;
    }

    public int getVehicleId() {
        return vehicleId;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public VehicleType getVehicleType() {
        return vehicleType;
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

    public String getSlotLabel() {
        return String.format("F%d-S%02d", floorNo, slotNo);
    }

    public LocalDateTime getEntryTime() {
        return entryTime;
    }

    public LocalDateTime getExitTime() {
        return exitTime;
    }

    public Integer getBilledHours() {
        return billedHours;
    }

    public BigDecimal getFeeAmount() {
        return feeAmount;
    }

    public boolean isActive() {
        return active;
    }
}
