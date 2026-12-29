package com.ananyo.razorpay.merchant.service.impl;

import com.ananyo.razorpay.common.dto.SettlementBankDetails;
import com.ananyo.razorpay.common.dto.WebhookTarget;
import com.ananyo.razorpay.common.enums.MerchantStatus;
import com.ananyo.razorpay.common.exception.ResourceNotFoundException;
import com.ananyo.razorpay.merchant.api.MerchantLookupService;
import com.ananyo.razorpay.merchant.entity.Merchant;
import com.ananyo.razorpay.merchant.repository.MerchantRepository;
import com.ananyo.razorpay.merchant.repository.MerchantWebhookConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.encrypt.BytesEncryptor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class MerchantLookupSerciveImpl implements MerchantLookupService {

    private final MerchantWebhookConfigRepository merchantWebhookConfigRepository;
    private final MerchantRepository merchantRepository;
    private final BytesEncryptor bytesEncryptor;

    @Override
    public List<WebhookTarget> getActiveConfigForEvent(UUID merchantId, String eventType) {
        return merchantWebhookConfigRepository.findByMerchant_IdAndEnabledTrue(merchantId)
                .stream()
                .filter(config -> config.isSubscribedTo(eventType))
                .map(config -> {
                    byte[] cipherBytes = Base64.getDecoder().decode(config.getWebhookSecret());
                    byte[] decryptedSecretBytes = bytesEncryptor.decrypt(cipherBytes);
                    return new WebhookTarget(
                            config.getId(),
                            config.getTargetUrl(),
                            new String(decryptedSecretBytes, StandardCharsets.UTF_8)
                    );
                })
                .toList();
    }

    @Override
    public List<UUID> listActiveMechantIds() {
        return merchantRepository.findByStatus(MerchantStatus.ACTIVE)
                .stream().map(Merchant::getId).toList();
    }

    @Override
    public SettlementBankDetails getSettlementBankDetails(UUID merchantId) {
        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Merchant", merchantId));

        return new SettlementBankDetails(merchant.getSettlementBankAccount(),
                merchant.getSettlementBankIfsc(),
                merchant.getSettlementAccountHolderName()
        );
    }
}
