package com.example.solimus.entities;

import com.example.solimus.enums.TreasuryAccountType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// ============================================================================
// COMPTE DE TRÉSORERIE (« wallet ») DU SYNDIC : Banque, Caisse, Orange Money, Wave…
// ============================================================================
// Créé dans les paramètres. Toutes les dépenses et tous les encaissements passent par ces comptes
// (TreasuryEntry). Solde = solde d'ouverture + Σ débits − Σ crédits, jamais stocké.
// Un compte peut être limité à une résidence (residence non null) ou servir à toutes (null).
// ============================================================================
@Entity
@Table(name = "treasury_accounts", indexes = @Index(name = "idx_treasury_account_syndic", columnList = "syndic_id"))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "syndic_id", nullable = false)
    private User syndic;

    // Résidence couverte ; null = compte commun à toutes les résidences du syndic
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "residence_id")
    private Residence residence;

    @Column(nullable = false, length = 100)
    private String name;

    // Catégorie paramétrable (Banque, Caisse, Orange Money, Wave, ou catégorie ajoutée par le syndic)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private TreasuryCategory category;

    // Nature système, reprise de la catégorie (rapprochement des paiements, découvert autorisé pour BANQUE)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    private TreasuryAccountType type;

    // N° de compte bancaire, numéro marchand Wave / OM… (facultatif)
    @Column(name = "account_number", length = 100)
    private String accountNumber;

    @Column(name = "opening_balance", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal openingBalance = BigDecimal.ZERO;

    @Column(name = "opening_date")
    private java.time.LocalDate openingDate;

    // Compte utilisé par défaut pour les encaissements automatiques (paiements de charges validés)
    @Column(name = "default_for_collections", nullable = false)
    @Builder.Default
    private boolean defaultForCollections = false;

    // Compte utilisé par défaut pour les paiements automatiques (prestataires)
    @Column(name = "default_for_payments", nullable = false)
    @Builder.Default
    private boolean defaultForPayments = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
