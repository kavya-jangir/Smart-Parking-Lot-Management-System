package com.smartparking.model;

import com.smartparking.strategy.FeeCalculationStrategy;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Large SUV vehicle: ₹60 for the first hour, ₹30 for each additional hour.
 */
public final class Suv extends Vehicle {

    public static final BigDecimal FIRST_HOUR_RATE = new BigDecimal("60.00");
    public static final BigDecimal ADDITIONAL_HOUR_RATE = new BigDecimal("30.00");

    public Suv(Integer vehicleId, String registrationNumber, String ownerName, LocalDateTime createdAt) {
        this(vehicleId, registrationNumber, ownerName, createdAt, null);
    }

    public Suv(Integer vehicleId,
               String registrationNumber,
               String ownerName,
               LocalDateTime createdAt,
               FeeCalculationStrategy feeStrategy) {
        super(vehicleId, registrationNumber, VehicleType.SUV, ownerName, createdAt, feeStrategy);
    }

    @Override
    public BigDecimal calculateFeeForBilledHours(long billedHours) {
        return getFeeStrategy().calculateFee(billedHours, FIRST_HOUR_RATE, ADDITIONAL_HOUR_RATE);
    }

    @Override
    public BigDecimal getFirstHourRate() {
        return FIRST_HOUR_RATE;
    }

    @Override
    public BigDecimal getAdditionalHourRate() {
        return ADDITIONAL_HOUR_RATE;
    }
}
