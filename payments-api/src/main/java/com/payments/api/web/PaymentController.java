package com.payments.api.web;

import com.payments.api.payment.PaymentResult;
import com.payments.api.payment.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments")
public class PaymentController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(summary = "Crea un pago", description = "Reenviar la misma Idempotency-Key con el mismo cuerpo "
            + "devuelve el pago original sin duplicarlo.")
    @ApiResponse(responseCode = "201", description = "Pago creado en estado PENDING")
    @ApiResponse(responseCode = "200", description = "Reintento idempotente: se devuelve el pago ya creado")
    @ApiResponse(responseCode = "400", description = "Request inválida")
    @ApiResponse(responseCode = "422", description = "La Idempotency-Key ya se usó con otro cuerpo")
    public ResponseEntity<PaymentResponse> create(
            @Parameter(description = "Clave única generada por el cliente (por ejemplo un UUID)")
            @RequestHeader(IDEMPOTENCY_KEY) @NotBlank @Size(max = 100) String idempotencyKey,
            @Valid @RequestBody CreatePaymentRequest request) {

        PaymentResult result = paymentService.create(idempotencyKey, request.toCommand());
        PaymentResponse body = PaymentResponse.from(result.payment());

        if (result.replayed()) {
            return ResponseEntity.ok().header(IDEMPOTENT_REPLAYED, "true").body(body);
        }
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(body.id()).toUri();
        return ResponseEntity.created(location).body(body);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta un pago")
    @ApiResponse(responseCode = "404", description = "El pago no existe")
    public PaymentResponse get(@PathVariable UUID id) {
        return PaymentResponse.from(paymentService.get(id));
    }
}
