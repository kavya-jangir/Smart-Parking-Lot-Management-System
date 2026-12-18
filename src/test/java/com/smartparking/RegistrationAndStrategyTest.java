package com.smartparking;

import com.smartparking.exception.InvalidRegistrationException;
import com.smartparking.model.ParkingSlot;
import com.smartparking.model.SlotStatus;
import com.smartparking.model.SlotType;
import com.smartparking.model.VehicleType;
import com.smartparking.service.SlotSeederService;
import com.smartparking.strategy.FloorBalancingStrategy;
import com.smartparking.strategy.NearestToEntranceStrategy;
import com.smartparking.strategy.SlotAllocationStrategy;
import com.smartparking.util.RegistrationValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistrationAndStrategyTest {

    @Test
    @DisplayName("Validates and normalizes registration numbers to uppercase without separators")
    void testRegistrationNormalization() throws InvalidRegistrationException {
        assertEquals("RJ14AB1234", RegistrationValidator.normalizeAndValidate("  rj14 ab-1234 "));
        assertEquals("DL1C0001", RegistrationValidator.normalizeAndValidate("dl1c0001"));
        assertEquals("22BH1234AA", RegistrationValidator.normalizeAndValidate("22bh1234aa"));
    }

    @Test
    @DisplayName("Rejects invalid registration formats")
    void testInvalidRegistrations() {
        assertThrows(InvalidRegistrationException.class, () -> RegistrationValidator.normalizeAndValidate(null));
        assertThrows(InvalidRegistrationException.class, () -> RegistrationValidator.normalizeAndValidate("   "));
        assertThrows(InvalidRegistrationException.class, () -> RegistrationValidator.normalizeAndValidate("INVALID123"));
        assertThrows(InvalidRegistrationException.class, () -> RegistrationValidator.normalizeAndValidate("1234ABCD"));
    }

    @Test
    @DisplayName("NearestToEntranceStrategy allocates lowest floor and slot, respecting vehicle fallback rules")
    void testNearestStrategyAndFallbacks() {
        List<ParkingSlot> layout = SlotSeederService.buildDefaultMallLayout();
        SlotAllocationStrategy nearest = new NearestToEntranceStrategy();

        // Bike gets F1-S01 (SMALL)
        ParkingSlot bikeSlot = nearest.selectFromMemory(VehicleType.BIKE, layout).orElseThrow();
        assertEquals("F1-S01", bikeSlot.getSlotLabel());
        assertEquals(SlotType.SMALL, bikeSlot.getSlotType());

        // Car gets F1-S07 (MEDIUM)
        ParkingSlot carSlot = nearest.selectFromMemory(VehicleType.CAR, layout).orElseThrow();
        assertEquals("F1-S07", carSlot.getSlotLabel());
        assertEquals(SlotType.MEDIUM, carSlot.getSlotType());

        // SUV gets F1-S15 (LARGE)
        ParkingSlot suvSlot = nearest.selectFromMemory(VehicleType.SUV, layout).orElseThrow();
        assertEquals("F1-S15", suvSlot.getSlotLabel());
        assertEquals(SlotType.LARGE, suvSlot.getSlotType());

        // Occupy all SMALL slots -> Bike falls back to MEDIUM (F1-S07)
        layout.stream()
                .filter(s -> s.getSlotType() == SlotType.SMALL)
                .forEach(s -> s.setStatus(SlotStatus.OCCUPIED));
        ParkingSlot bikeFallback = nearest.selectFromMemory(VehicleType.BIKE, layout).orElseThrow();
        assertEquals(SlotType.MEDIUM, bikeFallback.getSlotType());

        // Occupy all LARGE slots -> SUV cannot fall back to MEDIUM or SMALL
        layout.stream()
                .filter(s -> s.getSlotType() == SlotType.LARGE)
                .forEach(s -> s.setStatus(SlotStatus.OCCUPIED));
        Optional<ParkingSlot> suvFull = nearest.selectFromMemory(VehicleType.SUV, layout);
        assertTrue(suvFull.isEmpty());
    }

    @Test
    @DisplayName("FloorBalancingStrategy picks the floor with the most available slots")
    void testFloorBalancingStrategy() {
        List<ParkingSlot> layout = SlotSeederService.buildDefaultMallLayout();
        // Occupy 5 slots on Floor 1 and 2 slots on Floor 2 -> Floor 3 has the most free slots (20)
        layout.stream().filter(s -> s.getFloorNo() == 1 && s.getSlotNo() <= 5)
                .forEach(s -> s.setStatus(SlotStatus.OCCUPIED));
        layout.stream().filter(s -> s.getFloorNo() == 2 && s.getSlotNo() <= 2)
                .forEach(s -> s.setStatus(SlotStatus.OCCUPIED));

        SlotAllocationStrategy balancing = new FloorBalancingStrategy();
        ParkingSlot selected = balancing.selectFromMemory(VehicleType.CAR, layout).orElseThrow();
        assertEquals(3, selected.getFloorNo());
        assertEquals(SlotType.MEDIUM, selected.getSlotType());
    }
}
