package com.payments.api.payment;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Calcula un hash SHA-256 canónico del contenido de la request. Se guarda junto con la Idempotency-Key
 * para detectar si un cliente reutiliza la misma key con un cuerpo diferente.
 */
@Component
public class RequestHasher {

    public String hash(CreatePaymentCommand command) {
        String canonical = String.join("|",
                command.amount().stripTrailingZeros().toPlainString(),
                command.currency(),
                command.payerId(),
                command.merchantId(),
                command.description() == null ? "" : command.description());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
