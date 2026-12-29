package com.ananyo.razorpay.operations.settlement;

import com.ananyo.razorpay.common.entity.Money;
import com.ananyo.razorpay.operations.settlement.dto.BankTransferResult;

import java.util.UUID;

public interface BankTransferProcessor {
    BankTransferResult initiate(UUID settlementId, UUID merchantId, Money amount,
                                String bankAccount, String ifsc);
}
