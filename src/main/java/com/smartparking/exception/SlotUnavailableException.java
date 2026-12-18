package com.smartparking.exception;

/**
 * Thrown when a targeted slot is unavailable, locked, or lost an optimistic version race.
 */
public class SlotUnavailableException extends ParkingException {

    public SlotUnavailableException(String message) {
        super(message);
    }

    public SlotUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
