package com.smartparking.model;

import com.smartparking.strategy.FeeCalculationStrategy;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Standard passenger car: ₹40 for the first hour, ₹20 for each additional hour.
 */
public final class Car extends Vehicle {

    public static final BigDecimal FIRST_HOUR_RATE = new BigDecimal("40.00");
    public static final BigDecimal ADDITIONAL_HOUR_RATE = new BigDecimal("20.00");

    public Car(Integer vehicleId, String registrationNumber, String ownerName, LocalDateTime createdAt) {
        this(vehicleId, registrationNumber, ownerName, createdAt, null);
    }

    public Car(Integer vehicleId,
               String registrationNumber,
               String ownerName,
               LocalDateTime createdAt,
               FeeCalculationStrategy feeStrategy) {
        super(vehicleId, registrationNumber, VehicleType.CAR, ownerName, createdAt, feeStrategy);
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
