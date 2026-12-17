package com.payments.api.web;

import com.payments.api.payment.CreatePaymentCommand;
import com.payments.api.payment.IdempotencyKeyConflictException;
import com.payments.api.payment.Payment;
import com.payments.api.payment.PaymentNotFoundException;
import com.payments.api.payment.PaymentResult;
import com.payments.api.payment.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@WebMvcTest(PaymentController.class)
class PaymentControllerTest {

    private static final String VALID_BODY = """
            {"amount": 1500.00, "currency": "ARS", "payerId": "customer-42", "merchantId": "merchant-7"}
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void createReturns201WithLocation() {
        Payment payment = samplePayment();
        when(paymentService.create(eq("key-1"), any(CreatePaymentCommand.class)))
                .thenReturn(new PaymentResult(payment, false));

        assertThat(post("key-1", VALID_BODY))
                .hasStatus(HttpStatus.CREATED)
                .hasHeader("Location", "http://localhost/api/v1/payments/" + payment.getId())
                .bodyJson()
                .hasPathSatisfying("$.status", status -> assertThat(status).asString().isEqualTo("PENDING"));
    }

    @Test
    void replayReturns200AndFlagsTheResponse() {
        when(paymentService.create(eq("key-1"), any(CreatePaymentCommand.class)))
                .thenReturn(new PaymentResult(samplePayment(), true));

        assertThat(post("key-1", VALID_BODY))
                .hasStatusOk()
                .hasHeader(PaymentController.IDEMPOTENT_REPLAYED, "true");
    }

    @Test
    void invalidBodyReturnsProblemDetailWithFieldErrors() {
        String body = """
                {"amount": -5, "currency": "pesos", "payerId": "", "merchantId": "m"}
                """;

        assertThat(post("key-1", body))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.errors[*].field", fields -> assertThat(fields).asList()
                        .containsExactlyInAnyOrder("amount", "currency", "payerId"));
        verifyNoInteractions(paymentService);
    }

    @Test
    void missingIdempotencyKeyIsRejected() {
        assertThat(mvc.post().uri("/api/v1/payments").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        verifyNoInteractions(paymentService);
    }

    @Test
    void blankIdempotencyKeyIsRejected() {
        assertThat(post(" ", VALID_BODY))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.errors[0].field",
                        field -> assertThat(field).asString().isEqualTo(PaymentController.IDEMPOTENCY_KEY));
        verifyNoInteractions(paymentService);
    }

    @Test
    void reusedKeyWithAnotherBodyReturns422() {
        when(paymentService.create(eq("key-1"), any(CreatePaymentCommand.class)))
                .thenThrow(new IdempotencyKeyConflictException("key-1"));

        assertThat(post("key-1", VALID_BODY))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void unknownPaymentReturns404ProblemDetail() {
        UUID id = UUID.randomUUID();
        when(paymentService.get(id)).thenThrow(new PaymentNotFoundException(id));

        assertThat(mvc.get().uri("/api/v1/payments/{id}", id))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.title", title -> assertThat(title).asString().isEqualTo("Pago no encontrado"));
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult post(String key, String body) {
        return mvc.post().uri("/api/v1/payments")
                .header(PaymentController.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static Payment samplePayment() {
        return Payment.create("key-1", "hash",
                new CreatePaymentCommand(new BigDecimal("1500.00"), "ARS", "customer-42", "merchant-7", null));
    }
}
