package com.smartparking.service;

import com.smartparking.exception.PaymentFailedException;
import com.smartparking.model.PaymentMode;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulated payment gateway supporting deterministic forced failure or configurable random failure
 * so transactional rollback on payment failure can be demonstrated and tested.
 */
public class SimulatedPaymentGateway implements PaymentGateway {

    private volatile boolean forceFailure;
    private volatile double failureProbability;

    public SimulatedPaymentGateway() {
        this(false, 0.0);
    }

    public SimulatedPaymentGateway(boolean forceFailure, double failureProbability) {
        this.forceFailure = forceFailure;
        setFailureProbability(failureProbability);
    }

    @Override
    public String charge(String ticketCode, BigDecimal amount, PaymentMode mode) throws PaymentFailedException {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new PaymentFailedException("Invalid payment amount: " + amount);
        }
        if (forceFailure) {
            throw new PaymentFailedException("Simulated " + mode + " gateway failure for ticket " + ticketCode);
        }
        if (failureProbability > 0.0 && ThreadLocalRandom.current().nextDouble() < failureProbability) {
            throw new PaymentFailedException("Random " + mode + " gateway timeout for ticket " + ticketCode);
        }
        return "TXN-" + mode.name() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    public boolean isForceFailure() {
        return forceFailure;
    }

    public void setForceFailure(boolean forceFailure) {
        this.forceFailure = forceFailure;
    }

    public double getFailureProbability() {
        return failureProbability;
    }

    public void setFailureProbability(double failureProbability) {
        if (failureProbability < 0.0 || failureProbability > 1.0) {
            throw new IllegalArgumentException("failureProbability must be between 0.0 and 1.0");
        }
        this.failureProbability = failureProbability;
    }
}
