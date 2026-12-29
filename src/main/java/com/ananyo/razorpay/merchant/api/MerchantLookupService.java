package com.ananyo.razorpay.merchant.api;

import com.ananyo.razorpay.common.dto.SettlementBankDetails;
import com.ananyo.razorpay.common.dto.WebhookTarget;

import java.util.List;
import java.util.UUID;

public interface MerchantLookupService {
    List<WebhookTarget> getActiveConfigForEvent(UUID merchantId, String eventType);

    List<UUID> listActiveMechantIds();

    SettlementBankDetails getSettlementBankDetails(UUID merchantId);
}
