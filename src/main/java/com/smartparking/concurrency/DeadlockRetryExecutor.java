package com.smartparking.concurrency;

import com.smartparking.exception.DatabaseConnectionException;
import com.smartparking.exception.ParkingException;

import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Executes a transactional operation and automatically retries on MySQL deadlock errors
 * (SQLState {@code 40001} or vendor error code {@code 1213}) using exponential backoff with jitter.
 */
public class DeadlockRetryExecutor {

    private static final String MYSQL_DEADLOCK_SQL_STATE = "40001";
    private static final int MYSQL_DEADLOCK_ERROR_CODE = 1213;

    private final int maxRetries;
    private final long baseBackoffMillis;

    public DeadlockRetryExecutor(int maxRetries, long baseBackoffMillis) {
        this.maxRetries = Math.max(1, maxRetries);
        this.baseBackoffMillis = Math.max(1L, baseBackoffMillis);
    }

    @FunctionalInterface
    public interface TransactionalTask<T> {
        T execute() throws ParkingException, SQLException;
    }

    public <T> T executeWithRetry(TransactionalTask<T> task) throws ParkingException {
        int attempt = 0;
        while (true) {
            attempt++;
            try {
                return task.execute();
            } catch (SQLException e) {
                if (isDeadlockException(e) && attempt <= maxRetries) {
                    sleepBackoff(attempt);
                    continue;
                }
                throw new DatabaseConnectionException("Database error after " + attempt + " attempt(s): " + e.getMessage(), e);
            }
        }
    }

    public static boolean isDeadlockException(SQLException e) {
        SQLException current = e;
        while (current != null) {
            if (MYSQL_DEADLOCK_SQL_STATE.equals(current.getSQLState())
                    || current.getErrorCode() == MYSQL_DEADLOCK_ERROR_CODE) {
                return true;
            }
            current = current.getNextException();
        }
        return false;
    }

    private void sleepBackoff(int attempt) throws DatabaseConnectionException {
        long exponential = baseBackoffMillis * (1L << Math.min(attempt - 1, 6));
        long jitter = ThreadLocalRandom.current().nextLong(0L, baseBackoffMillis + 1L);
        try {
            Thread.sleep(exponential + jitter);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new DatabaseConnectionException("Interrupted while backing off from database deadlock.", ie);
        }
    }
}
