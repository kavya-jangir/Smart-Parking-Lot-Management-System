package com.smartparking.config;

import com.smartparking.exception.DatabaseConnectionException;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Immutable application and database configuration loaded from {@code db.properties}.
 * Never hardcodes database passwords.
 */
public final class AppConfig {

    public static final String DEFAULT_PROPERTIES_FILE = "db.properties";

    private final String dbUrl;
    private final String dbUsername;
    private final String dbPassword;

    private final int poolInitialSize;
    private final int poolMaxSize;
    private final int validationTimeoutSeconds;
    private final long acquireTimeoutMillis;

    private final int deadlockMaxRetries;
    private final long deadlockBackoffMillis;

    private final boolean lostTicketEnabled;
    private final BigDecimal lostTicketPenalty;
    private final boolean overstayEnabled;
    private final int overstayThresholdHours;
    private final BigDecimal overstaySurcharge;

    private AppConfig(Properties props) throws DatabaseConnectionException {
        this.dbUrl = resolveRequired(props, "db.url", "SMART_PARKING_DB_URL");
        this.dbUsername = resolveRequired(props, "db.username", "SMART_PARKING_DB_USER");
        this.dbPassword = resolvePassword(props, "db.password", "SMART_PARKING_DB_PASSWORD");

        this.poolInitialSize = parsePositiveInt(props, "pool.initialSize", 5);
        this.poolMaxSize = Math.max(this.poolInitialSize, parsePositiveInt(props, "pool.maxSize", 20));
        this.validationTimeoutSeconds = parsePositiveInt(props, "pool.validationTimeoutSeconds", 2);
        this.acquireTimeoutMillis = parsePositiveLong(props, "pool.acquireTimeoutMillis", 5000L);

        this.deadlockMaxRetries = parsePositiveInt(props, "concurrency.deadlockMaxRetries", 5);
        this.deadlockBackoffMillis = parsePositiveLong(props, "concurrency.deadlockBackoffMillis", 25L);

        this.lostTicketEnabled = Boolean.parseBoolean(props.getProperty("fee.lostTicket.enabled", "false").trim());
        this.lostTicketPenalty = new BigDecimal(props.getProperty("fee.lostTicket.penalty", "200.00").trim());
        this.overstayEnabled = Boolean.parseBoolean(props.getProperty("fee.overstay.enabled", "false").trim());
        this.overstayThresholdHours = parsePositiveInt(props, "fee.overstay.thresholdHours", 24);
        this.overstaySurcharge = new BigDecimal(props.getProperty("fee.overstay.surcharge", "100.00").trim());
    }

    /**
     * Loads configuration from {@code db.properties} in the working directory or on the classpath.
     */
    public static AppConfig loadDefault() throws DatabaseConnectionException {
        Path localFile = Path.of(DEFAULT_PROPERTIES_FILE);
        if (Files.isRegularFile(localFile)) {
            return loadFromPath(localFile);
        }
        Properties props = new Properties();
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream(DEFAULT_PROPERTIES_FILE)) {
            if (in != null) {
                props.load(in);
                return new AppConfig(props);
            }
        } catch (IOException e) {
            throw new DatabaseConnectionException("Failed to read classpath db.properties", e);
        }
        throw new DatabaseConnectionException(
                "Missing 'db.properties'. Copy 'db.properties.example' to 'db.properties' and configure your MySQL credentials."
        );
    }

    /**
     * Loads configuration from an explicit file path.
     */
    public static AppConfig loadFromPath(Path path) throws DatabaseConnectionException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            return new AppConfig(props);
        } catch (IOException e) {
            throw new DatabaseConnectionException("Failed to load configuration from " + path, e);
        }
    }

    /**
     * Builds an {@link AppConfig} directly from a {@link Properties} instance (useful for tests).
     */
    public static AppConfig fromProperties(Properties properties) throws DatabaseConnectionException {
        return new AppConfig(properties);
    }

    private static String resolveRequired(Properties props, String key, String envKey)
            throws DatabaseConnectionException {
        String envVal = System.getenv(envKey);
        String value = (envVal != null && !envVal.isBlank()) ? envVal : props.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new DatabaseConnectionException("Missing required property '" + key + "' in db.properties.");
        }
        return value.trim();
    }

    private static String resolvePassword(Properties props, String key, String envKey)
            throws DatabaseConnectionException {
        String envVal = System.getenv(envKey);
        String value = envVal != null ? envVal : props.getProperty(key);
        if (value == null || "YOUR_MYSQL_PASSWORD_HERE".equals(value.trim())) {
            throw new DatabaseConnectionException(
                    "Database password is not configured. Set '" + key + "' in db.properties (or " + envKey + ")."
            );
        }
        return value;
    }

    private static int parsePositiveInt(Properties props, String key, int defaultValue) {
        String raw = props.getProperty(key);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        int parsed = Integer.parseInt(raw.trim());
        return parsed > 0 ? parsed : defaultValue;
    }

    private static long parsePositiveLong(Properties props, String key, long defaultValue) {
        String raw = props.getProperty(key);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        long parsed = Long.parseLong(raw.trim());
        return parsed > 0L ? parsed : defaultValue;
    }

    public String getDbUrl() {
        return dbUrl;
    }

    public String getDbUsername() {
        return dbUsername;
    }

    public String getDbPassword() {
        return dbPassword;
    }

    public int getPoolInitialSize() {
        return poolInitialSize;
    }

    public int getPoolMaxSize() {
        return poolMaxSize;
    }

    public int getValidationTimeoutSeconds() {
        return validationTimeoutSeconds;
    }

    public long getAcquireTimeoutMillis() {
        return acquireTimeoutMillis;
    }

    public int getDeadlockMaxRetries() {
        return deadlockMaxRetries;
    }

    public long getDeadlockBackoffMillis() {
        return deadlockBackoffMillis;
    }

    public boolean isLostTicketEnabled() {
        return lostTicketEnabled;
    }

    public BigDecimal getLostTicketPenalty() {
        return lostTicketPenalty;
    }

    public boolean isOverstayEnabled() {
        return overstayEnabled;
    }

    public int getOverstayThresholdHours() {
        return overstayThresholdHours;
    }

    public BigDecimal getOverstaySurcharge() {
        return overstaySurcharge;
    }
}
