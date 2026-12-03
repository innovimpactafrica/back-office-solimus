package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Dépense enregistrée : écriture sur le compte + situation du poste budgétaire après la dépense. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseResultDTO {
    private TreasuryEntryDTO entry;
    private BigDecimal accountBalance;
    private Long budgetId;
    private String budgetReference;
    private Long budgetItemId;
    private String budgetItemLabel;
    private BigDecimal plannedAmount;
    private BigDecimal realizedAmount;
    private BigDecimal remainingAmount;
    private boolean overBudget;
    private String warning;
}
