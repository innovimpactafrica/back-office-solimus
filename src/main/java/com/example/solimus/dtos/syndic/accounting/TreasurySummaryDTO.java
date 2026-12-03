package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Entrées / sorties sur une période (défaut : mois en cours), calculées en base sur toutes les écritures. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasurySummaryDTO {
    private LocalDate from;
    private LocalDate to;
    /** Σ débits : encaissements, recharges, virements internes reçus. */
    private BigDecimal totalIn;
    /** Σ crédits : dépenses, factures payées, virements internes émis. */
    private BigDecimal totalOut;
    /** totalIn − totalOut */
    private BigDecimal net;
    private long entryCount;
    /** Solde actuel (trésorerie) des comptes actifs dans le périmètre filtré. */
    private BigDecimal currentBalance;
}
