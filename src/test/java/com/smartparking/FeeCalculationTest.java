package com.smartparking;

import com.smartparking.model.Bike;
import com.smartparking.model.Car;
import com.smartparking.model.Suv;
import com.smartparking.model.Vehicle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FeeCalculationTest {

    @ParameterizedTest(name = "BIKE duration={0}m -> billed={1}h, fee=INR {2}")
    @CsvSource({
            "0, 1, 20.00",
            "59, 1, 20.00",
            "60, 1, 20.00",
            "61, 2, 30.00",
            "130, 3, 40.00",
            "180, 3, 40.00"
    })
    void testBikeFeeBoundaryCases(long minutes, long expectedHours, String expectedFee) {
        Vehicle bike = new Bike(1, "RJ14BK1001", "Alice", null);
        Duration duration = Duration.ofMinutes(minutes);

        assertEquals(expectedHours, bike.calculateBilledHours(duration));
        assertEquals(new BigDecimal(expectedFee), bike.calculateParkingFee(duration));
    }

    @ParameterizedTest(name = "CAR duration={0}m -> billed={1}h, fee=INR {2}")
    @CsvSource({
            "0, 1, 40.00",
            "59, 1, 40.00",
            "60, 1, 40.00",
            "61, 2, 60.00",
            "130, 3, 80.00",
            "180, 3, 80.00"
    })
    void testCarFeeBoundaryCases(long minutes, long expectedHours, String expectedFee) {
        Vehicle car = new Car(2, "RJ14CR2002", "Bob", null);
        Duration duration = Duration.ofMinutes(minutes);

        assertEquals(expectedHours, car.calculateBilledHours(duration));
        assertEquals(new BigDecimal(expectedFee), car.calculateParkingFee(duration));
    }

    @ParameterizedTest(name = "SUV duration={0}m -> billed={1}h, fee=INR {2}")
    @CsvSource({
            "0, 1, 60.00",
            "59, 1, 60.00",
            "60, 1, 60.00",
            "61, 2, 90.00",
            "130, 3, 120.00",
            "180, 3, 120.00"
    })
    void testSuvFeeBoundaryCases(long minutes, long expectedHours, String expectedFee) {
        Vehicle suv = new Suv(3, "RJ14SV3003", "Charlie", null);
        Duration duration = Duration.ofMinutes(minutes);

        assertEquals(expectedHours, suv.calculateBilledHours(duration));
        assertEquals(new BigDecimal(expectedFee), suv.calculateParkingFee(duration));
    }

    @Test
    @DisplayName("60 minutes + 1 second rounds up to 2 billed hours")
    void testSubMinuteRemainderRoundsUp() {
        Vehicle car = new Car(4, "RJ14CR4004", null, null);
        Duration sixtyMinutesOneSecond = Duration.ofSeconds(3601);

        assertEquals(2L, car.calculateBilledHours(sixtyMinutesOneSecond));
        assertEquals(new BigDecimal("60.00"), car.calculateParkingFee(sixtyMinutesOneSecond));
    }

    @Test
    @DisplayName("Negative duration throws IllegalArgumentException")
    void testNegativeDurationRejected() {
        Vehicle bike = new Bike(5, "RJ14BK5005", null, null);
        assertThrows(IllegalArgumentException.class, () -> bike.calculateParkingFee(Duration.ofMinutes(-1)));
    }
}
