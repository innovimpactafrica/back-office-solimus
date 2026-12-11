package com.example.solimus.dtos.payment;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// [Prestataire] Recharge du wallet payée par Wave / Orange Money : ce montant est crédité au wallet
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MobileMoneyWalletRechargeDTO {

    @NotNull(message = "Le montant de la recharge est obligatoire")
    @Positive(message = "Le montant doit être positif")
    @Schema(description = "Montant à payer et à créditer sur le wallet (FCFA, entier, entre le minimum et le maximum de /info)", example = "5000")
    private BigDecimal amount;

    @JsonProperty("return_url")
    @JsonAlias("returnUrl")
    @Size(max = 500, message = "return_url : 500 caractères maximum")
    @Schema(description = "Redirection de l'app après paiement (reçoit ?paymentStatus=success|failed&ref=…)", example = "solimus://wallet/recharge/success")
    private String returnUrl;

    @JsonProperty("cancel_url")
    @JsonAlias("cancelUrl")
    @Size(max = 500, message = "cancel_url : 500 caractères maximum")
    @Schema(description = "Redirection de l'app après annulation (reçoit ?paymentStatus=failed&ref=…)", example = "solimus://wallet/recharge/cancel")
    private String cancelUrl;
}
