package com.smartparking.util;

import com.smartparking.model.ExitReceipt;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.ParkingTicket;
import com.smartparking.model.SlotStatus;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Formats printable entry tickets, exit receipts, and the live ASCII floor dashboard.
 */
public final class ReceiptPrinter {

    private static final DateTimeFormatter DT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ReceiptPrinter() {
    }

    public static String formatTicket(ParkingTicket ticket) {
        return """
                +------------------------------------------+
                |       SMART MALL PARKING - TICKET        |
                +------------------------------------------+
                  Ticket ID   : %s
                  Vehicle Reg : %s (%s)
                  Slot        : %s [%s]
                  Floor       : %d
                  Entry Time  : %s
                +------------------------------------------+
                """.formatted(
                ticket.ticketCode(),
                ticket.registrationNumber(),
                ticket.vehicleType(),
                ticket.slotLabel(),
                ticket.slotType(),
                ticket.floorNo(),
                DT_FORMAT.format(ticket.entryTime())
        );
    }

    public static String formatReceipt(ExitReceipt receipt) {
        Duration d = receipt.actualDuration();
        long hours = d.toHours();
        long mins = d.toMinutesPart();
        return """
                +------------------------------------------+
                |       SMART MALL PARKING - RECEIPT       |
                +------------------------------------------+
                  Ticket ID   : %s
                  Vehicle Reg : %s (%s)
                  Slot        : %s
                  Entry Time  : %s
                  Exit Time   : %s
                  Duration    : %dh %02dm
                  Billed Hrs  : %d hr(s)
                  Payment Mode: %s
                  Tx Ref      : %s
                  Total Paid  : INR %s%s%s
                +------------------------------------------+
                """.formatted(
                receipt.ticketCode(),
                receipt.registrationNumber(),
                receipt.vehicleType(),
                receipt.slotLabel(),
                DT_FORMAT.format(receipt.entryTime()),
                DT_FORMAT.format(receipt.exitTime()),
                hours,
                mins,
                receipt.billedHours(),
                receipt.paymentMode(),
                receipt.transactionRef(),
                receipt.totalAmount(),
                receipt.lostTicketApplied() ? " (incl. lost-ticket)" : "",
                receipt.overstayApplied() ? " (incl. overstay)" : ""
        );
    }

    public static String formatAsciiDashboard(List<ParkingSlot> slots, BigDecimal todayRevenue, String activeStrategy) {
        Map<Integer, List<ParkingSlot>> byFloor = new TreeMap<>();
        int occupied = 0;
        for (ParkingSlot s : slots) {
            byFloor.computeIfAbsent(s.getFloorNo(), f -> new java.util.ArrayList<>()).add(s);
            if (s.getStatus() == SlotStatus.OCCUPIED) {
                occupied++;
            }
        }
        int total = slots.size();
        int available = total - occupied;
        double occupancyPct = total == 0 ? 0.0 : (occupied * 100.0) / total;

        StringBuilder sb = new StringBuilder();
        sb.append("\n==================== LIVE PARKING DASHBOARD ====================\n");
        sb.append(String.format("Strategy: %-18s | Occupied: %d/%d (%.1f%%) | Free: %d | Today's Revenue: INR %s%n",
                activeStrategy, occupied, total, occupancyPct, available, todayRevenue));
        sb.append("Legend: [S/M/L = Slot Size]  [.] = Available   [X] = Occupied   [!] = Maintenance\n");
        sb.append("----------------------------------------------------------------\n");

        for (Map.Entry<Integer, List<ParkingSlot>> entry : byFloor.entrySet()) {
            sb.append(String.format("Floor %d: ", entry.getKey()));
            int count = 0;
            for (ParkingSlot slot : entry.getValue()) {
                char sizeCode = slot.getSlotType().name().charAt(0);
                char stateCode = switch (slot.getStatus()) {
                    case AVAILABLE -> '.';
                    case OCCUPIED -> 'X';
                    case MAINTENANCE -> '!';
                };
                sb.append(String.format("%02d:%c%c ", slot.getSlotNo(), sizeCode, stateCode));
                count++;
                if (count == 10) {
                    sb.append("\n         ");
                }
            }
            sb.append('\n');
        }
        sb.append("================================================================\n");
        return sb.toString();
    }
}
