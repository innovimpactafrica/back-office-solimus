package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Compte de trésorerie avec son solde (solde d'ouverture + débits − crédits). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryAccountDTO {
    private Long id;
    private String name;
    private Long categoryId;
    private String categoryName;
    private com.example.solimus.enums.TreasuryAccountType type;
    private String typeLabel;
    private String accountNumber;
    private Long residenceId;
    private String residenceName;
    private BigDecimal openingBalance;
    private LocalDate openingDate;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private BigDecimal balance;
    private boolean defaultForCollections;
    private boolean defaultForPayments;
    private boolean active;
    private LocalDateTime createdAt;
}
