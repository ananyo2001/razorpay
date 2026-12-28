package com.ananyo.razorpay.operations.webhook;

import com.ananyo.razorpay.common.enums.WebhookEventStatus;
import com.ananyo.razorpay.operations.entity.WebhookEvent;
import com.ananyo.razorpay.operations.repository.DlqEventRepository;
import com.ananyo.razorpay.operations.repository.WebhookEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class WebhookDeliveryExecutor {

    private final WebhookEventRepository webhookEventRepository;
    private final WebhookRetryQueue webhookRetryQueue;
    private final RestClient restClient;
    private final WebhookDlqRecorder webhookDlqRecorder;

    private static final List<Duration> BACKOFF = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofMinutes(2), Duration.ofMinutes(8), Duration.ofMinutes(24));

    private final int MAX_ATTEMPTS = 7;

    @Value("${app.webhook.delivery.signature-header:X-Razorpay-Signature}")
    private String signatureHeader;

    @Transactional
    public void deliver(UUID webhookEventId){
        Optional<WebhookEvent> webhookEvent = webhookEventRepository.findById(webhookEventId);

        if (webhookEvent.isEmpty()){
            log.warn("No webhook event found for id: {}", webhookEventId);
            return;
        }

        WebhookEvent event = webhookEvent.get();

        if(event.getStatus() == WebhookEventStatus.DELIVERED || event.getStatus() == WebhookEventStatus.DEAD){
            log.warn("Cannot deliver the event {} in status: {}", webhookEventId, event.getStatus().name());
            return;
        }

        event.setAttempts(event.getAttempts()+1);
        event.setLastAttemptAt(LocalDateTime.now());

        try{
            var response = restClient.post()
                    .uri(event.getTargetUrl())
                    .header(signatureHeader, event.getSignature())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "event", event.getEventType(),
                            "payload", event.getPayload()
                    )).retrieve()
                    .toBodilessEntity();
            int statusCode = response.getStatusCode().value();
            event.setLastResponseCode(statusCode);

            if (response.getStatusCode().is2xxSuccessful()){
                event.setStatus(WebhookEventStatus.DELIVERED);
                event.setDeliveredAt(LocalDateTime.now());
                webhookEventRepository.save(event);
                return;
            }

            handleAttemptFailed(event, "HTTP"+statusCode);

        }catch (Exception e){
            event.setLastResponseBody(e.getMessage());
            handleAttemptFailed(event, e.getMessage());
        }

    }

    private void handleAttemptFailed(WebhookEvent event, String error){
        event.setLastResponseBody(error);
        if (event.getAttempts() >= MAX_ATTEMPTS){
            event.setStatus(WebhookEventStatus.DEAD);
            //DLQ recording.
            webhookDlqRecorder.recordAfterAttemptsExhausted(event, error);
            return;
        }

        Duration backoff = BACKOFF.get(event.getAttempts()-1);
        LocalDateTime nextRetryAt = LocalDateTime.now().plus(backoff);
        event.setStatus(WebhookEventStatus.FAILED);
        event.setNextRetryAt(nextRetryAt);
        webhookEventRepository.save(event);
        webhookRetryQueue.enqueue(event.getId(), nextRetryAt);
    }
}
