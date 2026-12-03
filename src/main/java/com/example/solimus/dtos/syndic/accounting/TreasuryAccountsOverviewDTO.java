package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Liste des comptes de trésorerie et trésorerie totale (comptes actifs). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryAccountsOverviewDTO {
    private BigDecimal totalBalance;
    private int accountCount;
    private List<TreasuryAccountDTO> accounts;
}
