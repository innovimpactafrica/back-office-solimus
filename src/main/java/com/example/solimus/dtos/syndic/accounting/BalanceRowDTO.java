package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Ligne de balance : N° compte, tiers, mouvements et soldes débit / crédit. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BalanceRowDTO {
    private String accountNumber;
    private Long partyId;
    private String name;
    private BigDecimal movementsDebit;
    private BigDecimal movementsCredit;
    private BigDecimal balanceDebit;
    private BigDecimal balanceCredit;
}
