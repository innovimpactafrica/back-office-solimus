package com.example.solimus.dtos.syndic.accounting;

import com.example.solimus.enums.TreasuryAccountType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Création / modification d'un compte de trésorerie. En modification, seuls les champs envoyés changent. */
@Data
public class TreasuryAccountRequestDTO {
    @Size(max = 100, message = "Nom : 100 caractères maximum")
    @Schema(example = "Banque CBAO", description = "Obligatoire à la création")
    private String name;

    @Schema(example = "1", description = "Catégorie du compte (GET /api/syndic/treasury/categories). Obligatoire à la création, sauf si type est fourni")
    private Long categoryId;

    @Schema(example = "BANQUE", description = "Ancien champ : nature BANQUE, CAISSE, ORANGE_MONEY, WAVE, FREE_MONEY ou AUTRE ; "
            + "sert seulement si categoryId est absent (la catégorie par défaut de cette nature est alors utilisée)")
    private TreasuryAccountType type;

    @Size(max = 100)
    @Schema(example = "SN012 01001 012345678901 23")
    private String accountNumber;

    @Schema(description = "Résidence couverte ; absent = compte commun à toutes les résidences")
    private Long residenceId;

    @DecimalMin(value = "0", message = "Le solde d'ouverture ne peut pas être négatif")
    @Schema(example = "250000", description = "Modifiable tant qu'aucune écriture n'est passée")
    private BigDecimal openingBalance;

    private LocalDate openingDate;

    @Schema(description = "Compte des encaissements automatiques (paiements de charges validés)")
    private Boolean defaultForCollections;

    @Schema(description = "Compte des paiements automatiques (prestataires)")
    private Boolean defaultForPayments;

    @Schema(description = "false = compte clôturé (plus aucune opération)")
    private Boolean active;
}
