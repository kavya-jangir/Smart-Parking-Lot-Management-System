package com.smartparking.exception;

/**
 * Thrown when payment authorization or persistence fails during vehicle exit.
 */
public class PaymentFailedException extends ParkingException {

    public PaymentFailedException(String message) {
        super(message);
    }

    public PaymentFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
