package com.smartparking.exception;

/**
 * Thrown when no compatible parking slot is available for the incoming vehicle.
 */
public class ParkingFullException extends ParkingException {

    public ParkingFullException(String message) {
        super(message);
    }
}
