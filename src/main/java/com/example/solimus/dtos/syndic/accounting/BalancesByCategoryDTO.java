package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** État des wallets : solde total (trésorerie) et solde par catégorie. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BalancesByCategoryDTO {
    private BigDecimal totalBalance;
    private List<TreasuryCategoryDTO> categories;
}
