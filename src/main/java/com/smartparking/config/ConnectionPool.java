package com.smartparking.config;

import com.smartparking.exception.DatabaseConnectionException;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Custom thread-safe JDBC connection pool backed by a {@link BlockingQueue}.
 * Supports configurable initial/max size, connection validation, automatic replacement of stale
 * connections, try-with-resources return semantics via dynamic proxy, and graceful shutdown.
 */
public class ConnectionPool implements AutoCloseable {

    private final String url;
    private final String username;
    private final String password;
    private final int maxSize;
    private final int validationTimeoutSeconds;
    private final long acquireTimeoutMillis;

    private final BlockingQueue<Connection> idleConnections;
    private final Set<Connection> allPhysicalConnections = ConcurrentHashMap.newKeySet();
    private final AtomicInteger totalCreatedCount = new AtomicInteger(0);
    private final AtomicBoolean shutdown = new AtomicBoolean(false);

    public ConnectionPool(AppConfig config) throws DatabaseConnectionException {
        this(
                config.getDbUrl(),
                config.getDbUsername(),
                config.getDbPassword(),
                config.getPoolInitialSize(),
                config.getPoolMaxSize(),
                config.getValidationTimeoutSeconds(),
                config.getAcquireTimeoutMillis()
        );
    }

    public ConnectionPool(String url,
                          String username,
                          String password,
                          int initialSize,
                          int maxSize,
                          int validationTimeoutSeconds,
                          long acquireTimeoutMillis) throws DatabaseConnectionException {
        if (maxSize < 1 || initialSize < 0 || initialSize > maxSize) {
            throw new IllegalArgumentException("Invalid pool sizes: initial=" + initialSize + ", max=" + maxSize);
        }
        this.url = url;
        this.username = username;
        this.password = password;
        this.maxSize = maxSize;
        this.validationTimeoutSeconds = validationTimeoutSeconds;
        this.acquireTimeoutMillis = acquireTimeoutMillis;
        this.idleConnections = new LinkedBlockingQueue<>(maxSize);

        for (int i = 0; i < initialSize; i++) {
            try {
                Connection physical = createPhysicalConnection();
                idleConnections.offer(physical);
            } catch (DatabaseConnectionException e) {
                shutdown();
                throw e;
            }
        }
    }

    /**
     * Acquires a validated connection from the pool.
     * Calling {@code close()} on the returned handle returns the underlying connection to the pool.
     */
    public Connection getConnection() throws DatabaseConnectionException {
        if (shutdown.get()) {
            throw new DatabaseConnectionException("ConnectionPool has been shut down.");
        }

        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(acquireTimeoutMillis);

        while (!shutdown.get()) {
            Connection candidate = idleConnections.poll();
            if (candidate != null) {
                if (isConnectionHealthy(candidate)) {
                    return wrapConnection(candidate);
                }
                discardPhysicalConnection(candidate);
                continue;
            }

            if (tryReserveNewConnectionSlot()) {
                try {
                    Connection fresh = createPhysicalConnection();
                    return wrapConnection(fresh);
                } catch (DatabaseConnectionException e) {
                    totalCreatedCount.decrementAndGet();
                    throw e;
                }
            }

            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L) {
                throw new DatabaseConnectionException(
                        "Timed out waiting for a pooled database connection after " + acquireTimeoutMillis + " ms."
                );
            }

            try {
                Connection awaited = idleConnections.poll(remainingNanos, TimeUnit.NANOSECONDS);
                if (awaited != null) {
                    if (isConnectionHealthy(awaited)) {
                        return wrapConnection(awaited);
                    }
                    discardPhysicalConnection(awaited);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DatabaseConnectionException("Interrupted while waiting for a database connection.", e);
            }
        }

        throw new DatabaseConnectionException("ConnectionPool has been shut down.");
    }

    /**
     * Returns a physical connection back to the idle queue or closes it if the pool is shut down.
     */
    private void releasePhysicalConnection(Connection physical) {
        if (physical == null) {
            return;
        }
        if (shutdown.get()) {
            discardPhysicalConnection(physical);
            return;
        }
        try {
            if (!physical.getAutoCommit()) {
                physical.rollback();
                physical.setAutoCommit(true);
            }
            if (!isConnectionHealthy(physical) || !idleConnections.offer(physical)) {
                discardPhysicalConnection(physical);
            }
        } catch (SQLException e) {
            discardPhysicalConnection(physical);
        }
    }

    private boolean tryReserveNewConnectionSlot() {
        while (true) {
            int current = totalCreatedCount.get();
            if (current >= maxSize) {
                return false;
            }
            if (totalCreatedCount.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    private Connection createPhysicalConnection() throws DatabaseConnectionException {
        try {
            Connection conn = DriverManager.getConnection(url, username, password);
            allPhysicalConnections.add(conn);
            return conn;
        } catch (SQLException e) {
            throw new DatabaseConnectionException("Unable to open MySQL connection to " + url + ": " + e.getMessage(), e);
        }
    }

    private boolean isConnectionHealthy(Connection conn) {
        try {
            return conn != null && !conn.isClosed() && conn.isValid(validationTimeoutSeconds);
        } catch (SQLException e) {
            return false;
        }
    }

    private void discardPhysicalConnection(Connection conn) {
        if (allPhysicalConnections.remove(conn)) {
            totalCreatedCount.decrementAndGet();
        }
        try {
            if (conn != null && !conn.isClosed()) {
                conn.close();
            }
        } catch (SQLException ignored) {
            // Best-effort close on broken/stale connection
        }
    }

    /**
     * Wraps a physical {@link Connection} so {@code close()} returns it to the pool instead of closing the socket.
     */
    private Connection wrapConnection(Connection physical) {
        AtomicBoolean handleClosed = new AtomicBoolean(false);
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("close".equals(name)) {
                        if (handleClosed.compareAndSet(false, true)) {
                            releasePhysicalConnection(physical);
                        }
                        return null;
                    }
                    if ("isClosed".equals(name)) {
                        return handleClosed.get() || physical.isClosed();
                    }
                    if ("toString".equals(name)) {
                        return "PooledConnection(" + physical + ")";
                    }
                    if ("equals".equals(name)) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name)) {
                        return System.identityHashCode(proxy);
                    }
                    if (handleClosed.get()) {
                        throw new SQLException("Connection handle has already been closed.");
                    }
                    try {
                        return method.invoke(physical, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }
        );
    }

    /**
     * Gracefully shuts down the pool and closes all tracked physical connections.
     */
    public void shutdown() {
        if (shutdown.compareAndSet(false, true)) {
            idleConnections.clear();
            for (Connection conn : allPhysicalConnections) {
                try {
                    if (!conn.isClosed()) {
                        conn.close();
                    }
                } catch (SQLException ignored) {
                    // Best-effort close during shutdown
                }
            }
            allPhysicalConnections.clear();
            totalCreatedCount.set(0);
        }
    }

    @Override
    public void close() {
        shutdown();
    }

    public int getIdleCount() {
        return idleConnections.size();
    }

    public int getTotalCount() {
        return totalCreatedCount.get();
    }

    public int getMaxSize() {
        return maxSize;
    }

    public boolean isShutdown() {
        return shutdown.get();
    }
}
