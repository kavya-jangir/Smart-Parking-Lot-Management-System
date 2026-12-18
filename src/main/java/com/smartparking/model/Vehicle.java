package com.smartparking.model;

import com.smartparking.strategy.FeeCalculationStrategy;
import com.smartparking.strategy.HourlyTieredFeeStrategy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Abstract base class for parked vehicles.
 * Combines the Template Method pattern ({@link #calculateParkingFee(Duration)}) with
 * polymorphic subclass rate calculation ({@link #calculateFeeForBilledHours(long)}).
 */
public abstract class Vehicle {

    private static final FeeCalculationStrategy DEFAULT_FEE_STRATEGY = new HourlyTieredFeeStrategy();

    private final Integer vehicleId;
    private final String registrationNumber;
    private final VehicleType vehicleType;
    private final String ownerName;
    private final LocalDateTime createdAt;
    private final FeeCalculationStrategy feeStrategy;

    protected Vehicle(Integer vehicleId,
                      String registrationNumber,
                      VehicleType vehicleType,
                      String ownerName,
                      LocalDateTime createdAt,
                      FeeCalculationStrategy feeStrategy) {
        this.vehicleId = vehicleId;
        this.registrationNumber = Objects.requireNonNull(registrationNumber, "registrationNumber must not be null");
        this.vehicleType = Objects.requireNonNull(vehicleType, "vehicleType must not be null");
        this.ownerName = ownerName;
        this.createdAt = createdAt;
        this.feeStrategy = feeStrategy != null ? feeStrategy : DEFAULT_FEE_STRATEGY;
    }

    /**
     * Factory method creating the appropriate concrete {@link Vehicle} subclass.
     */
    public static Vehicle of(Integer vehicleId,
                             String registrationNumber,
                             VehicleType type,
                             String ownerName,
                             LocalDateTime createdAt) {
        return switch (type) {
            case BIKE -> new Bike(vehicleId, registrationNumber, ownerName, createdAt);
            case CAR -> new Car(vehicleId, registrationNumber, ownerName, createdAt);
            case SUV -> new Suv(vehicleId, registrationNumber, ownerName, createdAt);
        };
    }

    /**
     * Convenience factory for unregistered/new vehicle instances.
     */
    public static Vehicle of(String registrationNumber, VehicleType type, String ownerName) {
        return of(null, registrationNumber, type, ownerName, null);
    }

    /**
     * Template Method: computes billed hours using the configured strategy and delegates
     * actual tariff computation to the concrete vehicle subclass.
     */
    public final BigDecimal calculateParkingFee(Duration duration) {
        long billedHours = feeStrategy.calculateBilledHours(duration);
        return calculateFeeForBilledHours(billedHours);
    }

    /**
     * Computes billed hours for a given stay duration using this vehicle's fee strategy.
     */
    public final long calculateBilledHours(Duration duration) {
        return feeStrategy.calculateBilledHours(duration);
    }

    /**
     * Polymorphic fee calculation per vehicle type for a pre-computed number of billed hours.
     */
    public abstract BigDecimal calculateFeeForBilledHours(long billedHours);

    public abstract BigDecimal getFirstHourRate();

    public abstract BigDecimal getAdditionalHourRate();

    protected FeeCalculationStrategy getFeeStrategy() {
        return feeStrategy;
    }

    public Integer getVehicleId() {
        return vehicleId;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public VehicleType getVehicleType() {
        return vehicleType;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return vehicleType + "[" + registrationNumber + "]";
    }
}
