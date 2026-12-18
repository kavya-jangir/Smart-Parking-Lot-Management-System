package com.smartparking.strategy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/**
 * Standard tiered hourly fee strategy:
 * - Stay up to 60 minutes = 1 billed hour (first-hour rate only).
 * - Any partial additional hour = charged as a full additional hour (e.g., 2h10m = 3 hours).
 */
public class HourlyTieredFeeStrategy implements FeeCalculationStrategy {

    private static final long SECONDS_PER_HOUR = 3600L;

    @Override
    public long calculateBilledHours(Duration duration) {
        if (duration == null || duration.isNegative()) {
            throw new IllegalArgumentException("Parking duration must be non-null and non-negative.");
        }
        long totalSeconds = duration.getSeconds();
        if (totalSeconds <= SECONDS_PER_HOUR) {
            return 1L;
        }
        return (totalSeconds + SECONDS_PER_HOUR - 1L) / SECONDS_PER_HOUR;
    }

    @Override
    public BigDecimal calculateFee(long billedHours, BigDecimal firstHourRate, BigDecimal additionalHourRate) {
        if (billedHours < 1L) {
            throw new IllegalArgumentException("Billed hours must be at least 1.");
        }
        BigDecimal additionalHours = BigDecimal.valueOf(billedHours - 1L);
        return firstHourRate
                .add(additionalHourRate.multiply(additionalHours))
                .setScale(2, RoundingMode.HALF_UP);
    }
}
