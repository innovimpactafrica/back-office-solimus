package com.example.solimus.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// ============================================================================
// RÉGLAGES DU WALLET PRESTATAIRE — gérés uniquement par l'admin Solimus
// ============================================================================
// Table à un seul enregistrement (id toujours 1). Une colonne vide reprend la valeur par défaut de
// la configuration (variables d'environnement), ce qui garde le comportement existant tant que
// l'admin n'a rien modifié.
// ============================================================================
@Entity
@Table(name = "provider_wallet_settings")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProviderWalletSettings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id;

    // Recharge : montants autorisés (FCFA)
    @Column(name = "min_recharge_amount", precision = 19, scale = 2)
    private BigDecimal minRechargeAmount;

    @Column(name = "max_recharge_amount", precision = 19, scale = 2)
    private BigDecimal maxRechargeAmount;

    // Recharge par preuve : nombre maximum de preuves en attente par prestataire
    @Column(name = "max_pending_recharges")
    private Integer maxPendingRecharges;

    // Texte affiché sur l'écran de recharge
    @Column(name = "recharge_instructions", length = 1000)
    private String rechargeInstructions;

    // Accès aux demandes de travaux : solde STRICTEMENT supérieur à ce seuil (FCFA)
    @Column(name = "min_wallet_balance", precision = 19, scale = 2)
    private BigDecimal minWalletBalance;

    // Commission Solimus prélevée sur le wallet à la fin des travaux (% du TTC du devis)
    @Column(name = "travaux_commission_rate", precision = 5, scale = 2)
    private BigDecimal travauxCommissionRate;

    // Canaux de recharge ouverts aux prestataires
    @Column(name = "online_recharge_enabled")
    private Boolean onlineRechargeEnabled;

    @Column(name = "wave_enabled")
    private Boolean waveEnabled;

    @Column(name = "orange_money_enabled")
    private Boolean orangeMoneyEnabled;

    @Column(name = "proof_recharge_enabled")
    private Boolean proofRechargeEnabled;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @ManyToOne
    @JoinColumn(name = "updated_by_id")
    private User updatedBy;
}
