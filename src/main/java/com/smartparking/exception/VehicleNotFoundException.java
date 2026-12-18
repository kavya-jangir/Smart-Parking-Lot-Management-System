package com.smartparking.exception;

/**
 * Thrown when a vehicle or active parking session cannot be found.
 */
public class VehicleNotFoundException extends ParkingException {

    public VehicleNotFoundException(String message) {
        super(message);
    }
}
