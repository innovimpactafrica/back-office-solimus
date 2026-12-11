package com.example.solimus.services.provider.wallet;

import java.math.BigDecimal;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Réglages du wallet prestataire figés pour les tests unitaires (sans base). */
public final class WalletSettingsTestSupport {

    private WalletSettingsTestSupport() {
    }

    /** Réglages par défaut (recharge 500 – 5 000 000, 3 en attente, seuil 1000) avec ce taux de commission. */
    public static ProviderWalletSettingsService withCommissionRate(BigDecimal rate) {
        return settings(new BigDecimal("500"), new BigDecimal("5000000"), 3, "Wave Solimus", new BigDecimal("1000"), rate);
    }

    public static ProviderWalletSettingsService withMinWalletBalance(BigDecimal minWalletBalance) {
        return settings(new BigDecimal("500"), new BigDecimal("5000000"), 3, "Wave Solimus", minWalletBalance, BigDecimal.ZERO);
    }

    public static ProviderWalletSettingsService settings(BigDecimal minRecharge, BigDecimal maxRecharge, int maxPending,
                                                         String instructions, BigDecimal minWalletBalance, BigDecimal rate) {
        ProviderWalletSettingsService service = mock(ProviderWalletSettingsService.class);
        org.mockito.Mockito.lenient().when(service.current()).thenReturn(new ProviderWalletSettingsService.Effective(minRecharge, maxRecharge,
                maxPending, instructions, minWalletBalance, rate, true, true, true, true));
        return service;
    }
}
