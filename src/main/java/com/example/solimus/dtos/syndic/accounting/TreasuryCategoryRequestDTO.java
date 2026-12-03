package com.example.solimus.dtos.syndic.accounting;

import com.example.solimus.enums.TreasuryAccountType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Création / modification d'une catégorie de compte. En modification, seuls les champs envoyés changent. */
@Data
public class TreasuryCategoryRequestDTO {
    @Size(max = 60, message = "Nom : 60 caractères maximum")
    @Schema(example = "Free Money", description = "Obligatoire à la création")
    private String name;

    @Schema(example = "FREE_MONEY", description = "Nature : BANQUE (découvert autorisé), CAISSE, ORANGE_MONEY, WAVE, FREE_MONEY "
            + "ou AUTRE. Sert à rapprocher automatiquement un paiement Wave / Orange Money du bon compte. Défaut : AUTRE")
    private TreasuryAccountType nature;

    @Schema(description = "false = catégorie masquée pour les nouveaux comptes")
    private Boolean active;
}
