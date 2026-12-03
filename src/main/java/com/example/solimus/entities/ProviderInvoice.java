package com.example.solimus.entities;

import com.example.solimus.enums.ProviderInvoiceStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// ============================================================================
// FACTURE PRESTATAIRE (module Factures) — payée depuis un compte de trésorerie
// ============================================================================
// Prestataire de la plateforme (provider) OU fournisseur externe (supplierName). Le bouton « Payer »
// crée une écriture de décaissement (TreasuryEntry PAIEMENT_FACTURE) ; paiements partiels autorisés.
// ============================================================================
@Entity
@Table(name = "provider_invoices", indexes = {
        @Index(name = "idx_provider_invoice_syndic", columnList = "syndic_id, status"),
        @Index(name = "idx_provider_invoice_intervention", columnList = "intervention_request_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProviderInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // FAC-000001, attribuée à la création
    @Column(unique = true, length = 30)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "syndic_id", nullable = false)
    private User syndic;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "residence_id")
    private Residence residence;

    // Prestataire inscrit sur Solimus (null pour un fournisseur externe)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_id")
    private User provider;

    // Nom du fournisseur externe, ou copie du nom du prestataire
    @Column(name = "supplier_name", nullable = false, length = 200)
    private String supplierName;

    @Column(name = "invoice_number", nullable = false, length = 100)
    private String invoiceNumber;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(nullable = false, length = 255)
    private String label;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "paid_amount", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    @Builder.Default
    private ProviderInvoiceStatus status = ProviderInvoiceStatus.A_PAYER;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "budget_item_id")
    private BudgetItem budgetItem;

    // Travaux concernés (facture créée automatiquement au paiement d'une intervention par le syndic)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "intervention_request_id")
    private InterventionRequest interventionRequest;

    @Column(name = "document_key", length = 500)
    private String documentKey;

    @Column(name = "document_name", length = 255)
    private String documentName;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public BigDecimal getRemainingAmount() {
        if (status == ProviderInvoiceStatus.ANNULEE) return BigDecimal.ZERO;
        BigDecimal paid = paidAmount == null ? BigDecimal.ZERO : paidAmount;
        return amount == null ? BigDecimal.ZERO : amount.subtract(paid).max(BigDecimal.ZERO);
    }
}
