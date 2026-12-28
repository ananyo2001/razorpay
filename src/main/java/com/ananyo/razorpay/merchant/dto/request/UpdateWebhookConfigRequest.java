package com.ananyo.razorpay.merchant.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateWebhookConfigRequest(

        @NotBlank(message = "Webhook URL is required")
        @Size(max = 500)
        @Pattern(regexp = "^https?://.+", message = "Wbhook URL must be a valid http(s) URL")
        String targetUrl,

        // Comma-separated fine-grained ebent type names (eg: "PAYMENT_STATUS_CHANGED,REFUND_CREATED").
        // Null/blank/"ALL" sunscribes to every event types.
        @Size(max = 1000)
        String eventTypes
) {
}
