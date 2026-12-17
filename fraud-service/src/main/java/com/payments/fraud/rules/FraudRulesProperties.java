package com.payments.fraud.rules;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.Set;

@ConfigurationProperties(prefix = "fraud.rules")
public record FraudRulesProperties(
        BigDecimal maxAmount,
        Set<String> supportedCurrencies,
        Set<String> blockedPayers,
        Set<String> blockedMerchants) {

    public FraudRulesProperties {
        supportedCurrencies = supportedCurrencies == null ? Set.of() : Set.copyOf(supportedCurrencies);
        blockedPayers = blockedPayers == null ? Set.of() : Set.copyOf(blockedPayers);
        blockedMerchants = blockedMerchants == null ? Set.of() : Set.copyOf(blockedMerchants);
    }
}
