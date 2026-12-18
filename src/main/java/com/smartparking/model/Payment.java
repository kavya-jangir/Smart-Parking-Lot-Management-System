package com.smartparking.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Immutable payment record linked to a completed parking session.
 */
public final class Payment {

    private final long paymentId;
    private final long recordId;
    private final BigDecimal amount;
    private final PaymentMode paymentMode;
    private final PaymentStatus paymentStatus;
    private final String transactionRef;
    private final LocalDateTime paidAt;

    public Payment(long paymentId,
                   long recordId,
                   BigDecimal amount,
                   PaymentMode paymentMode,
                   PaymentStatus paymentStatus,
                   String transactionRef,
                   LocalDateTime paidAt) {
        this.paymentId = paymentId;
        this.recordId = recordId;
        this.amount = Objects.requireNonNull(amount, "amount must not be null");
        this.paymentMode = Objects.requireNonNull(paymentMode, "paymentMode must not be null");
        this.paymentStatus = Objects.requireNonNull(paymentStatus, "paymentStatus must not be null");
        this.transactionRef = Objects.requireNonNull(transactionRef, "transactionRef must not be null");
        this.paidAt = Objects.requireNonNull(paidAt, "paidAt must not be null");
    }

    public long getPaymentId() {
        return paymentId;
    }

    public long getRecordId() {
        return recordId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public PaymentMode getPaymentMode() {
        return paymentMode;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public String getTransactionRef() {
        return transactionRef;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }
}
