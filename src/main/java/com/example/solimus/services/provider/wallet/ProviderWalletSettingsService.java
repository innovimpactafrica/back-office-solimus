package com.example.solimus.services.provider.wallet;

import com.example.solimus.dtos.admin.wallet.ProviderWalletSettingsDTO;
import com.example.solimus.entities.ProviderWalletSettings;
import com.example.solimus.entities.User;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.exceptions.ResourceNotFoundException;
import com.example.solimus.repositories.ProviderWalletSettingsRepository;
import com.example.solimus.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Réglages du wallet prestataire, modifiables UNIQUEMENT par l'admin Solimus
 * (GET / PUT /api/admin/wallet/provider-settings).
 * <p>
 * Tant qu'un réglage n'a pas été défini par l'admin, la valeur par défaut de la configuration
 * s'applique (mêmes variables qu'avant : comportement inchangé à la mise en production).
 * Le syndic ne règle rien ici : il crée les travaux et les envoie aux prestataires.
 */
@Slf4j
@Service
public class ProviderWalletSettingsService {

    private final ProviderWalletSettingsRepository repository;
    private final UserRepository userRepository;
    private final BigDecimal defaultMinRecharge;
    private final BigDecimal defaultMaxRecharge;
    private final int defaultMaxPending;
    private final String defaultInstructions;
    private final BigDecimal defaultMinWalletBalance;
    private final BigDecimal defaultCommissionRate;

    public ProviderWalletSettingsService(ProviderWalletSettingsRepository repository,
                                         UserRepository userRepository,
                                         @Value("${app.provider.recharge.min-amount:500}") BigDecimal defaultMinRecharge,
                                         @Value("${app.provider.recharge.max-amount:5000000}") BigDecimal defaultMaxRecharge,
                                         @Value("${app.provider.recharge.max-pending:3}") int defaultMaxPending,
                                         @Value("${app.provider.recharge.instructions:Rechargez votre compte avec Wave ou Orange Money : votre wallet est crédité dès que le paiement est confirmé. Vous pouvez aussi payer Solimus hors application et envoyer la preuve de paiement.}") String defaultInstructions,
                                         @Value("${app.provider.min-wallet-balance:1000}") BigDecimal defaultMinWalletBalance,
                                         @Value("${app.travaux.commission.default-rate:0}") BigDecimal defaultCommissionRate) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.defaultMinRecharge = defaultMinRecharge;
        this.defaultMaxRecharge = defaultMaxRecharge;
        this.defaultMaxPending = Math.max(1, defaultMaxPending);
        this.defaultInstructions = defaultInstructions;
        this.defaultMinWalletBalance = defaultMinWalletBalance;
        this.defaultCommissionRate = defaultCommissionRate;
    }

    /** Réglages en vigueur (enregistrés par l'admin, sinon valeurs par défaut). */
    public record Effective(BigDecimal minRechargeAmount, BigDecimal maxRechargeAmount, int maxPendingRecharges,
                            String rechargeInstructions, BigDecimal minWalletBalance, BigDecimal travauxCommissionRate,
                            boolean onlineRechargeEnabled, boolean waveEnabled, boolean orangeMoneyEnabled,
                            boolean proofRechargeEnabled) {
    }

    @Transactional(readOnly = true)
    public Effective current() {
        ProviderWalletSettings s = repository.findById(ProviderWalletSettings.SINGLETON_ID).orElse(null);
        if (s == null) {
            return new Effective(defaultMinRecharge, defaultMaxRecharge, defaultMaxPending, defaultInstructions,
                    defaultMinWalletBalance, defaultCommissionRate, true, true, true, true);
        }
        return new Effective(
                or(s.getMinRechargeAmount(), defaultMinRecharge),
                or(s.getMaxRechargeAmount(), defaultMaxRecharge),
                s.getMaxPendingRecharges() != null ? s.getMaxPendingRecharges() : defaultMaxPending,
                s.getRechargeInstructions() != null && !s.getRechargeInstructions().isBlank()
                        ? s.getRechargeInstructions() : defaultInstructions,
                or(s.getMinWalletBalance(), defaultMinWalletBalance),
                or(s.getTravauxCommissionRate(), defaultCommissionRate),
                !Boolean.FALSE.equals(s.getOnlineRechargeEnabled()),
                !Boolean.FALSE.equals(s.getWaveEnabled()),
                !Boolean.FALSE.equals(s.getOrangeMoneyEnabled()),
                !Boolean.FALSE.equals(s.getProofRechargeEnabled()));
    }

    @Transactional(readOnly = true)
    public ProviderWalletSettingsDTO get() {
        ProviderWalletSettings s = repository.findById(ProviderWalletSettings.SINGLETON_ID).orElse(null);
        return toDto(current(), s);
    }

    @Transactional
    public ProviderWalletSettingsDTO update(ProviderWalletSettingsDTO dto) {
        ProviderWalletSettings s = repository.findById(ProviderWalletSettings.SINGLETON_ID).orElseGet(() -> {
            ProviderWalletSettings created = new ProviderWalletSettings();
            created.setId(ProviderWalletSettings.SINGLETON_ID);
            return created;
        });
        if (dto.getMinRechargeAmount() != null) s.setMinRechargeAmount(wholeFcfa(dto.getMinRechargeAmount(), "recharge minimum"));
        if (dto.getMaxRechargeAmount() != null) s.setMaxRechargeAmount(wholeFcfa(dto.getMaxRechargeAmount(), "recharge maximum"));
        if (dto.getMaxPendingRecharges() != null) s.setMaxPendingRecharges(dto.getMaxPendingRecharges());
        if (dto.getRechargeInstructions() != null) s.setRechargeInstructions(dto.getRechargeInstructions().trim());
        if (dto.getMinWalletBalance() != null) s.setMinWalletBalance(wholeFcfa(dto.getMinWalletBalance(), "solde minimum"));
        if (dto.getTravauxCommissionRate() != null) s.setTravauxCommissionRate(dto.getTravauxCommissionRate());
        if (dto.getOnlineRechargeEnabled() != null) s.setOnlineRechargeEnabled(dto.getOnlineRechargeEnabled());
        if (dto.getWaveEnabled() != null) s.setWaveEnabled(dto.getWaveEnabled());
        if (dto.getOrangeMoneyEnabled() != null) s.setOrangeMoneyEnabled(dto.getOrangeMoneyEnabled());
        if (dto.getProofRechargeEnabled() != null) s.setProofRechargeEnabled(dto.getProofRechargeEnabled());

        // Cohérence des valeurs résultantes (y compris celles non modifiées)
        BigDecimal min = or(s.getMinRechargeAmount(), defaultMinRecharge);
        BigDecimal max = or(s.getMaxRechargeAmount(), defaultMaxRecharge);
        if (min.compareTo(max) > 0) {
            throw new BadRequestException("La recharge minimum (" + min.toPlainString()
                    + " FCFA) ne peut pas dépasser la recharge maximum (" + max.toPlainString() + " FCFA)");
        }
        boolean online = !Boolean.FALSE.equals(s.getOnlineRechargeEnabled());
        if (online && Boolean.FALSE.equals(s.getWaveEnabled()) && Boolean.FALSE.equals(s.getOrangeMoneyEnabled())) {
            throw new BadRequestException("Recharge en ligne activée : laissez au moins Wave ou Orange Money actif");
        }
        if (!online && Boolean.FALSE.equals(s.getProofRechargeEnabled())) {
            throw new BadRequestException("Laissez au moins un moyen de recharge ouvert (en ligne ou par preuve)");
        }

        s.setUpdatedBy(currentUser());
        s = repository.save(s);
        log.info("Réglages du wallet prestataire modifiés par l'admin {}", s.getUpdatedBy().getEmail());
        return toDto(current(), s);
    }

    private ProviderWalletSettingsDTO toDto(Effective e, ProviderWalletSettings s) {
        User by = s != null ? s.getUpdatedBy() : null;
        return ProviderWalletSettingsDTO.builder()
                .minRechargeAmount(e.minRechargeAmount())
                .maxRechargeAmount(e.maxRechargeAmount())
                .maxPendingRecharges(e.maxPendingRecharges())
                .rechargeInstructions(e.rechargeInstructions())
                .minWalletBalance(e.minWalletBalance())
                .travauxCommissionRate(e.travauxCommissionRate())
                .onlineRechargeEnabled(e.onlineRechargeEnabled())
                .waveEnabled(e.waveEnabled())
                .orangeMoneyEnabled(e.orangeMoneyEnabled())
                .proofRechargeEnabled(e.proofRechargeEnabled())
                .updatedAt(s != null ? s.getUpdatedAt() : null)
                .updatedByName(by != null ? (by.getFirstName() + " " + by.getLastName()).trim() : null)
                .build();
    }

    private static BigDecimal wholeFcfa(BigDecimal value, String field) {
        if (value.stripTrailingZeros().scale() > 0) {
            throw new BadRequestException("Le champ " + field + " doit être un nombre entier de FCFA");
        }
        return value;
    }

    private static BigDecimal or(BigDecimal value, BigDecimal fallback) {
        return value != null ? value : fallback;
    }

    private User currentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
    }
}
