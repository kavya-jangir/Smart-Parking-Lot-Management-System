package com.smartparking.exception;

/**
 * Thrown when a vehicle attempts to enter while it already has an active parking session.
 */
public class VehicleAlreadyParkedException extends ParkingException {

    public VehicleAlreadyParkedException(String registrationNumber) {
        super("Vehicle is already parked: " + registrationNumber);
    }

    public VehicleAlreadyParkedException(String message, Throwable cause) {
        super(message, cause);
    }
}
