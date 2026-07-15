package com.pcfactory.ecommerce.dto.webpay;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WebpayCommitResponse(
        String vci,
        BigDecimal amount,
        String status,
        @JsonProperty("buy_order") String buyOrder,
        @JsonProperty("session_id") String sessionId,
        @JsonProperty("authorization_code") String authorizationCode,
        @JsonProperty("payment_type_code") String paymentTypeCode,
        @JsonProperty("response_code") Integer responseCode,
        @JsonProperty("installments_number") Integer installmentsNumber
) {
}
