package com.example.solimus.entities;

import com.example.solimus.enums.TreasuryEntryCategory;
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
// ÉCRITURE DE TRÉSORERIE (journal d'un compte)
// ============================================================================
// Colonnes demandées : Date, N° pièce, N° facture, Référence, Bénéficiaire, Libellé, Date d'échéance,
// Débit (encaissement), Crédit (décaissement). Une écriture n'est jamais modifiée ni supprimée : une
// erreur se corrige par une écriture inverse (extourne), pour la traçabilité.
// sourceKey : clé unique des écritures automatiques (ex. CPY-000012) → jamais deux fois la même.
// ============================================================================
@Entity
@Table(name = "treasury_entries", indexes = {
        @Index(name = "idx_treasury_entry_account", columnList = "account_id, entry_date"),
        @Index(name = "idx_treasury_entry_coowner", columnList = "co_owner_id"),
        @Index(name = "idx_treasury_entry_provider", columnList = "provider_id"),
        @Index(name = "idx_treasury_entry_budget_item", columnList = "budget_item_id")
}, uniqueConstraints = @UniqueConstraint(name = "uk_treasury_entry_source", columnNames = {"source_key"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false)
    private TreasuryAccount account;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    // N° de pièce comptable, attribué automatiquement (PC-2026-000001) si non saisi
    @Column(name = "piece_number", length = 50)
    private String pieceNumber;

    @Column(name = "invoice_number", length = 100)
    private String invoiceNumber;

    @Column(length = 100)
    private String reference;

    @Column(length = 200)
    private String beneficiary;

    @Column(nullable = false, length = 255)
    private String label;

    @Column(name = "due_date")
    private LocalDate dueDate;

    // Encaissement (entrée d'argent)
    @Column(nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal debit = BigDecimal.ZERO;

    // Décaissement (sortie d'argent)
    @Column(nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal credit = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(40)")
    private TreasuryEntryCategory category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "residence_id")
    private Residence residence;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "co_owner_id")
    private User coOwner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_id")
    private User provider;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_invoice_id")
    private ProviderInvoice providerInvoice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "budget_item_id")
    private BudgetItem budgetItem;

    // Virement interne : même valeur sur les deux écritures (sortie et entrée)
    @Column(name = "transfer_ref", length = 40)
    private String transferRef;

    // true = créée automatiquement (paiement validé, paiement prestataire confirmé)
    @Column(nullable = false)
    @Builder.Default
    private boolean automatic = false;

    @Column(name = "source_key", length = 60)
    private String sourceKey;

    // Justificatif (MinIO), facultatif
    @Column(name = "document_key", length = 500)
    private String documentKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private User createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
