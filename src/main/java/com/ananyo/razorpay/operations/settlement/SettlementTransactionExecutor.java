package com.ananyo.razorpay.operations.settlement;

import com.ananyo.razorpay.common.dto.SettlementBankDetails;
import com.ananyo.razorpay.common.entity.Money;
import com.ananyo.razorpay.common.enums.EventAggregateType;
import com.ananyo.razorpay.common.enums.SettlementStatus;
import com.ananyo.razorpay.common.exception.ResourceNotFoundException;
import com.ananyo.razorpay.merchant.api.MerchantLookupService;
import com.ananyo.razorpay.operations.entity.Settlement;
import com.ananyo.razorpay.operations.entity.SettlementPayment;
import com.ananyo.razorpay.operations.entity.SettlementPaymentId;
import com.ananyo.razorpay.operations.repository.SettlementPaymentRepository;
import com.ananyo.razorpay.operations.repository.SettlementRepository;
import com.ananyo.razorpay.operations.settlement.dto.BankTransferResult;
import com.ananyo.razorpay.payment.api.PaymentLookupService;
import com.ananyo.razorpay.payment.entity.Payment;
import com.ananyo.razorpay.payment.outbox.OutboxEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

@Component
@Slf4j
@RequiredArgsConstructor
public class SettlementTransactionExecutor {

    private static final double FEE_RATE = 0.02;
    private static final double GST_RATE = 0.18;

    private final PaymentLookupService paymentLookupService;
    private final SettlementRepository settlementRepository;
    private final SettlementPaymentRepository settlementPaymentRepository;
    private final MerchantLookupService merchantLookupService;
    private final BankTransferProcessor bankTransferProcessor;
    // TODO: publisher inside its own db
    private final OutboxEventPublisher outboxEventPublisher;

    @Transactional
    public void processForMerchant(UUID merchantId, LocalDate settlementDate) {


        List<Payment> unsettledPayments = paymentLookupService.findUnsettledCapturedPayments(merchantId);

        if (unsettledPayments.isEmpty())
            return;

        log.info("Processing {} unsettled payments for merchantId: {} on {} date",
                unsettledPayments.size(), merchantId, settlementDate);

        Money gross = unsettledPayments.stream()
                .map(Payment::getAmount)
                .reduce(Money::add)
                .orElseThrow();

        int fee = Math.toIntExact(Math.round(gross.getAmountUnits() * FEE_RATE));
        int gst = Math.toIntExact(Math.round(fee * GST_RATE));
        Money feeAmount = Money.of(fee, gross.getCurrency());
        Money gstAmount = Money.of(gst, gross.getCurrency());
        Money netAmount = gross.subtract(feeAmount).subtract(gstAmount);

        Settlement settlement = Settlement.builder()
                .merchantId(merchantId)
                .grossAmount(gross)
                .feeAmount(feeAmount)
                .gstAmount(gstAmount)
                .netAmount(netAmount)
                .status(SettlementStatus.INITIATED)
                .build();
        settlementRepository.save(settlement);
        try {
            List<SettlementPayment> links = new ArrayList<>();
            for (Payment p : unsettledPayments) {
                links.add(SettlementPayment.builder()
                        .id(new SettlementPaymentId(settlement.getId(), p.getId()))
                        .settlement(settlement)
                        .build());
            }
            settlementPaymentRepository.saveAll(links);

            SettlementBankDetails settlementBankDetails = merchantLookupService.getSettlementBankDetails(merchantId);

            BankTransferResult bankTransferResult = bankTransferProcessor.initiate(settlement.getId(), merchantId,
                    netAmount, settlementBankDetails.accountNumber(), settlementBankDetails.ifsc());

            settlement.setStatus(SettlementStatus.TRANSFER_PENDING);
            settlement.setBankReference(bankTransferResult.registrationRef());
            settlementRepository.save(settlement);
        } catch (Exception e) {
            log.error("Settlement failed for settlement: {} on date: {}", settlement.getId(), settlementDate, e);
            settlement.setStatus(SettlementStatus.FAILED);
            settlementRepository.save(settlement);
        }

    }

    @Transactional
    public void resolveTransfer(UUID settlementId, String errorCode, String errorDescription) {

        Settlement settlement = settlementRepository.findById(settlementId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement", settlementId));

        if (settlement.getStatus() != SettlementStatus.TRANSFER_PENDING) {
            log.info("settlement resolved, skipping for id: {}", settlement.getId());
            return;
        }

        if (errorCode == null) { //success
            settlement.setStatus(SettlementStatus.PROCESSED);
            settlement.setProcessedAt(LocalDateTime.now());
            log.info("settlement processed successfully, settlementId: {}", settlementId);
            outboxEventPublisher.publish(EventAggregateType.SETTLEMENT, settlementId, "SETTLEMENT_PROCESSED",
                    Map.of(
                            "settlementId", settlementId,
                            "merchantId", settlement.getMerchantId(),
                            "status", settlement.getStatus().name(),
                            "settlementAmount", settlement.getNetAmount().getAmountUnits(),
                            "settlementCurrency", settlement.getNetAmount().getCurrency()
                    ));

        } else { //failed
            settlement.setStatus(SettlementStatus.FAILED);
            settlement.setFailureReason(errorCode + " : " + errorDescription);
            log.warn("settlement failed, settlementId: {}", settlementId);
            outboxEventPublisher.publish(EventAggregateType.SETTLEMENT, settlementId, "SETTLEMENT_FAILED",
                    Map.of(
                            "settlementId", settlementId,
                            "merchantId", settlement.getMerchantId(),
                            "status", settlement.getStatus().name(),
                            "settlementAmount", settlement.getNetAmount().getAmountUnits(),
                            "settlementCurrency", settlement.getNetAmount().getCurrency()
                    ));
        }
        settlementRepository.save(settlement);

    }


}
