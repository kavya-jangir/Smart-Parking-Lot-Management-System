package com.smartparking.service;

import com.smartparking.exception.PaymentFailedException;
import com.smartparking.model.PaymentMode;

import java.math.BigDecimal;

/**
 * Payment processing abstraction used during vehicle exit.
 */
public interface PaymentGateway {

    /**
     * Authorizes and captures the parking fee.
     *
     * @return unique transaction reference on success
     * @throws PaymentFailedException if payment is declined or gateway errors occur
     */
    String charge(String ticketCode, BigDecimal amount, PaymentMode mode) throws PaymentFailedException;
}
