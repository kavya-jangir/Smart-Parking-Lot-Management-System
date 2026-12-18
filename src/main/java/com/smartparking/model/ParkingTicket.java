package com.smartparking.model;

import java.time.LocalDateTime;

/**
 * Immutable printable entry ticket issued to the customer on vehicle entry.
 */
public record ParkingTicket(
        String ticketCode,
        String registrationNumber,
        VehicleType vehicleType,
        int slotId,
        int floorNo,
        int slotNo,
        SlotType slotType,
        LocalDateTime entryTime
) {
    public String slotLabel() {
        return String.format("F%d-S%02d", floorNo, slotNo);
    }
}
