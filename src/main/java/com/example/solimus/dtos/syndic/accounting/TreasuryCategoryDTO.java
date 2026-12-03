package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Catégorie de compte (Banque, Caisse, Orange Money, Wave… ou ajoutée par le syndic), avec le solde de ses comptes actifs. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryCategoryDTO {
    private Long id;
    private String name;
    private com.example.solimus.enums.TreasuryAccountType nature;
    private String natureLabel;
    private boolean system;
    private boolean active;
    private int accountCount;
    private BigDecimal balance;
}
