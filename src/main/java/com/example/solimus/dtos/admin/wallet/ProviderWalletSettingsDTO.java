package com.example.solimus.dtos.admin.wallet;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Réglages du wallet prestataire (admin). En lecture : valeurs en vigueur. En modification (PUT) :
 * seuls les champs envoyés sont changés, les autres gardent leur valeur.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProviderWalletSettingsDTO {

    @Schema(description = "Recharge minimum (FCFA)", example = "500")
    @DecimalMin(value = "1", message = "La recharge minimum doit être d'au moins 1 FCFA")
    private BigDecimal minRechargeAmount;

    @Schema(description = "Recharge maximum (FCFA)", example = "5000000")
    @DecimalMin(value = "1", message = "La recharge maximum doit être d'au moins 1 FCFA")
    private BigDecimal maxRechargeAmount;

    @Schema(description = "Recharges par preuve en attente de validation, par prestataire", example = "3")
    @Min(value = 1, message = "Au moins 1 recharge en attente doit être autorisée")
    @Max(value = 50, message = "50 recharges en attente au maximum")
    private Integer maxPendingRecharges;

    @Schema(description = "Texte affiché sur l'écran de recharge du prestataire")
    @Size(max = 1000, message = "Les instructions font 1000 caractères au maximum")
    private String rechargeInstructions;

    @Schema(description = "Solde minimum : le wallet doit être STRICTEMENT supérieur pour voir les demandes de travaux (FCFA)", example = "1000")
    @DecimalMin(value = "0", message = "Le solde minimum ne peut pas être négatif")
    private BigDecimal minWalletBalance;

    @Schema(description = "Commission Solimus sur les travaux, prélevée sur le wallet (% du TTC du devis)", example = "5")
    @DecimalMin(value = "0", message = "Le taux de commission ne peut pas être négatif")
    @DecimalMax(value = "100", message = "Le taux de commission ne peut pas dépasser 100 %")
    private BigDecimal travauxCommissionRate;

    @Schema(description = "Recharge en ligne par Wave / Orange Money (TouchPay GU) ouverte")
    private Boolean onlineRechargeEnabled;

    @Schema(description = "Wave proposé pour la recharge en ligne")
    private Boolean waveEnabled;

    @Schema(description = "Orange Money proposé pour la recharge en ligne")
    private Boolean orangeMoneyEnabled;

    @Schema(description = "Recharge par preuve de paiement (validée par l'admin) ouverte")
    private Boolean proofRechargeEnabled;

    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private LocalDateTime updatedAt;

    @Schema(accessMode = Schema.AccessMode.READ_ONLY)
    private String updatedByName;
}
