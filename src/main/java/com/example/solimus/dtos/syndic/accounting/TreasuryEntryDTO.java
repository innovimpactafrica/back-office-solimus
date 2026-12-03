package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Écriture de trésorerie : Date, N° pièce, N° facture, Référence, Bénéficiaire, Libellé, Échéance, Débit (encaissement), Crédit (décaissement). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryEntryDTO {
    private Long id;
    private Long accountId;
    private String accountName;
    private LocalDate entryDate;
    private String pieceNumber;
    private String invoiceNumber;
    private String reference;
    private String beneficiary;
    private String label;
    private LocalDate dueDate;
    private BigDecimal debit;
    private BigDecimal credit;
    private com.example.solimus.enums.TreasuryEntryCategory category;
    private String categoryLabel;
    private Long residenceId;
    private String residenceName;
    private Long coOwnerId;
    private String coOwnerName;
    private Long providerId;
    private Long providerInvoiceId;
    private String providerInvoiceReference;
    private Long budgetItemId;
    private String budgetItemLabel;
    private String transferRef;
    private boolean automatic;
    private boolean reversible;
    private String documentUrl;
    private String createdByName;
    private LocalDateTime createdAt;
}
