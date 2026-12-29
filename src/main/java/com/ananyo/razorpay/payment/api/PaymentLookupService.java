package com.ananyo.razorpay.payment.api;

import com.ananyo.razorpay.common.enums.PaymentStatus;
import com.ananyo.razorpay.payment.entity.Payment;

import java.util.List;
import java.util.UUID;

public interface PaymentLookupService {
    List<Payment> findUnsettledCapturedPayments(UUID merchantId);
}
