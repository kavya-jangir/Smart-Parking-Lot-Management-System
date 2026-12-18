package com.smartparking.exception;

/**
 * Thrown when acquiring or using a JDBC database connection fails.
 */
public class DatabaseConnectionException extends ParkingException {

    public DatabaseConnectionException(String message) {
        super(message);
    }

    public DatabaseConnectionException(String message, Throwable cause) {
        super(message, cause);
    }
}
