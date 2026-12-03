package com.example.solimus.entities;

import com.example.solimus.enums.TreasuryAccountType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

// ============================================================================
// CATÉGORIE DE COMPTE DE TRÉSORERIE (paramétrable par le syndic)
// ============================================================================
// Banque, Caisse, Orange Money, Wave sont créées par défaut (system = true, non supprimables) ; le syndic
// peut en ajouter (ex. « Free Money », « Coffre-fort »). nature : comportement du système (rapprochement
// d'un paiement Wave / Orange Money avec le bon compte, découvert autorisé pour BANQUE).
// ============================================================================
@Entity
@Table(name = "treasury_categories", indexes = @Index(name = "idx_treasury_category_syndic", columnList = "syndic_id"))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "syndic_id", nullable = false)
    private User syndic;

    @Column(nullable = false, length = 60)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    private TreasuryAccountType nature;

    // Catégorie créée par défaut : renommable, jamais supprimable
    @Column(name = "is_system", nullable = false)
    @Builder.Default
    private boolean system = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
