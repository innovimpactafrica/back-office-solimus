package com.example.solimus.dtos.syndic.accounting;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Virement interne : retrait d'un compte et versement sur un autre (ex. banque → caisse). */
@Data
public class InternalTransferRequestDTO {
    @NotNull(message = "Le compte à débiter est obligatoire")
    private Long fromAccountId;
    @NotNull(message = "Le compte à créditer est obligatoire")
    private Long toAccountId;
    @NotNull(message = "Le montant est obligatoire")
    @DecimalMin(value = "1", message = "Le montant doit être positif")
    @Schema(example = "100000")
    private BigDecimal amount;
    @Schema(description = "Défaut : aujourd'hui")
    private LocalDate entryDate;
    @Size(max = 255)
    @Schema(example = "Retrait banque pour alimenter la caisse")
    private String label;
    @Size(max = 50)
    private String pieceNumber;
    @Size(max = 100)
    private String reference;
}
