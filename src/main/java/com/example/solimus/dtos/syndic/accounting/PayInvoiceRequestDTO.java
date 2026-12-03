package com.example.solimus.dtos.syndic.accounting;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Bouton « Payer » d'une facture : écriture de décaissement sur le compte choisi. */
@Data
public class PayInvoiceRequestDTO {
    @NotNull(message = "Le compte de trésorerie est obligatoire")
    private Long treasuryAccountId;
    @DecimalMin(value = "1", message = "Le montant doit être positif")
    @Schema(description = "Défaut : reste à payer de la facture (paiement partiel possible)")
    private BigDecimal amount;
    @Schema(description = "Défaut : aujourd'hui")
    private LocalDate entryDate;
    @Size(max = 50)
    private String pieceNumber;
    @Size(max = 100)
    @Schema(example = "Chèque n° 0001234 / ID transaction Wave")
    private String reference;
    @Size(max = 255)
    private String label;
}
