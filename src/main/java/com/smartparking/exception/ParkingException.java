package com.smartparking.exception;

/**
 * Base exception for all domain and infrastructure errors in the Smart Parking system.
 */
public class ParkingException extends Exception {

    public ParkingException(String message) {
        super(message);
    }

    public ParkingException(String message, Throwable cause) {
        super(message, cause);
    }
}
