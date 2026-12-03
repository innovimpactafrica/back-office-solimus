package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Facture prestataire. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProviderInvoiceDTO {
    private Long id;
    private String reference;
    private String supplierName;
    private Long providerId;
    private Long residenceId;
    private String residenceName;
    private String invoiceNumber;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private String label;
    private BigDecimal amount;
    private BigDecimal paidAmount;
    private BigDecimal remainingAmount;
    private com.example.solimus.enums.ProviderInvoiceStatus status;
    private String statusLabel;
    private boolean overdue;
    private Long budgetItemId;
    private String budgetItemLabel;
    private Long interventionId;
    private String interventionTitle;
    private String documentUrl;
    private LocalDateTime createdAt;
}
