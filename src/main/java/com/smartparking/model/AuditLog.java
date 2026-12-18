package com.smartparking.model;

import java.time.LocalDateTime;

/**
 * Immutable audit trail entry for parking operations and anomalies.
 */
public final class AuditLog {

    private final long logId;
    private final String eventType;
    private final String registrationNumber;
    private final String slotLabel;
    private final String details;
    private final LocalDateTime createdAt;

    public AuditLog(long logId,
                    String eventType,
                    String registrationNumber,
                    String slotLabel,
                    String details,
                    LocalDateTime createdAt) {
        this.logId = logId;
        this.eventType = eventType;
        this.registrationNumber = registrationNumber;
        this.slotLabel = slotLabel;
        this.details = details;
        this.createdAt = createdAt;
    }

    public long getLogId() {
        return logId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public String getSlotLabel() {
        return slotLabel;
    }

    public String getDetails() {
        return details;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
