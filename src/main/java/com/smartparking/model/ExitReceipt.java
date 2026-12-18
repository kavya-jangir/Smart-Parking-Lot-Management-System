package com.smartparking.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Immutable printable exit receipt issued after payment succeeds and slot is released.
 */
public record ExitReceipt(
        String ticketCode,
        String registrationNumber,
        VehicleType vehicleType,
        int floorNo,
        int slotNo,
        LocalDateTime entryTime,
        LocalDateTime exitTime,
        Duration actualDuration,
        long billedHours,
        BigDecimal totalAmount,
        PaymentMode paymentMode,
        String transactionRef,
        boolean lostTicketApplied,
        boolean overstayApplied
) {
    public String slotLabel() {
        return String.format("F%d-S%02d", floorNo, slotNo);
    }
}
