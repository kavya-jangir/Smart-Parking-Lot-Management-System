package com.smartparking.strategy;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Strategy contract for calculating parking fees from stay duration and hourly rates.
 */
public interface FeeCalculationStrategy {

    /**
     * Converts an exact parking duration into billable whole hours.
     * Any stay up to 1 hour bills 1 hour; any partial additional hour bills a full extra hour.
     *
     * @param duration non-negative stay duration
     * @return billed hours (minimum 1)
     */
    long calculateBilledHours(Duration duration);

    /**
     * Computes total fee from billed hours using first-hour and additional-hour rates.
     *
     * @param billedHours        billed hours (minimum 1)
     * @param firstHourRate      charge for the first hour
     * @param additionalHourRate charge per additional hour after the first
     * @return computed parking fee scaled to 2 decimal places
     */
    BigDecimal calculateFee(long billedHours, BigDecimal firstHourRate, BigDecimal additionalHourRate);
}
