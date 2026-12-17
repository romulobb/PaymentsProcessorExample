package com.payments.api.web;

import com.payments.api.payment.CreatePaymentCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreatePaymentRequest(
        @Schema(example = "1500.00")
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 15, fraction = 2)
        BigDecimal amount,

        @Schema(example = "ARS", description = "Código ISO 4217")
        @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "debe ser un código ISO 4217 de 3 letras mayúsculas")
        String currency,

        @Schema(example = "customer-42")
        @NotBlank @Size(max = 64)
        String payerId,

        @Schema(example = "merchant-7")
        @NotBlank @Size(max = 64)
        String merchantId,

        @Schema(example = "Pedido #1234")
        @Size(max = 255)
        String description) {

    public CreatePaymentCommand toCommand() {
        return new CreatePaymentCommand(amount, currency, payerId, merchantId, description);
    }
}
