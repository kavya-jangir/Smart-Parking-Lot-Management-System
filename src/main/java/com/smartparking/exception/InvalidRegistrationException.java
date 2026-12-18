package com.smartparking.exception;

/**
 * Thrown when a vehicle registration number fails format validation.
 */
public class InvalidRegistrationException extends ParkingException {

    public InvalidRegistrationException(String message) {
        super(message);
    }
}
