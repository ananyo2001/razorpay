package com.ananyo.razorpay.operations.entity;

import com.ananyo.razorpay.common.entity.BaseEntity;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CompositeType;

import java.util.UUID;

@Embeddable
@Getter
@Setter
@AllArgsConstructor
public class SettlementPaymentId {
    private UUID settlementId;
    private UUID paymentId;
}
