package com.ananyo.razorpay.operations.repository;

import com.ananyo.razorpay.operations.entity.SettlementPayment;
import com.ananyo.razorpay.operations.entity.SettlementPaymentId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementPaymentRepository extends JpaRepository<SettlementPayment, SettlementPaymentId> {
}
