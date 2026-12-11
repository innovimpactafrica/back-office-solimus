package com.example.solimus.repositories;

import com.example.solimus.entities.ProviderWalletRecharge;
import com.example.solimus.enums.ProofStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProviderWalletRechargeRepository extends JpaRepository<ProviderWalletRecharge, Long> {

    // Verrou : deux validations simultanées ne créditent jamais deux fois la même recharge
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ProviderWalletRecharge r WHERE r.id = :id")
    Optional<ProviderWalletRecharge> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"provider", "reviewedBy"})
    @Query("SELECT r FROM ProviderWalletRecharge r WHERE r.id = :id")
    Optional<ProviderWalletRecharge> findWithProviderById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"provider", "reviewedBy"})
    @Query("SELECT r FROM ProviderWalletRecharge r WHERE r.provider.id = :providerId "
            + "AND (:status IS NULL OR r.status = :status) ORDER BY r.submittedAt DESC, r.id DESC")
    Page<ProviderWalletRecharge> findForProvider(@Param("providerId") Long providerId,
                                                 @Param("status") ProofStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"provider", "reviewedBy"})
    @Query("SELECT r FROM ProviderWalletRecharge r WHERE (:status IS NULL OR r.status = :status) "
            + "AND (CAST(:search AS String) IS NULL OR LOWER(r.reference) LIKE CAST(:search AS String) "
            + "OR LOWER(r.provider.email) LIKE CAST(:search AS String) "
            + "OR LOWER(r.provider.phone) LIKE CAST(:search AS String) "
            + "OR LOWER(CONCAT(r.provider.firstName, ' ', r.provider.lastName)) LIKE CAST(:search AS String)) "
            + "ORDER BY r.submittedAt DESC, r.id DESC")
    Page<ProviderWalletRecharge> searchForAdmin(@Param("status") ProofStatus status, @Param("search") String search,
                                                Pageable pageable);

    long countByStatus(ProofStatus status);

    long countByProviderIdAndStatus(Long providerId, ProofStatus status);

    // Compteurs « à valider par l'admin » : une recharge payée en ligne se confirme seule (exclue)
    long countByStatusAndOriginNot(ProofStatus status, com.example.solimus.enums.RechargeOrigin origin);

    long countByProviderIdAndStatusAndOriginNot(Long providerId, ProofStatus status,
                                                 com.example.solimus.enums.RechargeOrigin origin);

    // Recharge en ligne (référence RCW-) : lecture et verrou pour la confirmation GU
    @EntityGraph(attributePaths = {"provider"})
    Optional<ProviderWalletRecharge> findByReference(String reference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ProviderWalletRecharge r WHERE r.reference = :reference")
    Optional<ProviderWalletRecharge> findByReferenceForUpdate(@Param("reference") String reference);

    // Recharges en ligne restées sans confirmation (abandonnées) au-delà de la fenêtre de réconciliation GU
    java.util.List<ProviderWalletRecharge> findByOriginAndStatusAndSubmittedAtBefore(
            com.example.solimus.enums.RechargeOrigin origin, ProofStatus status, java.time.LocalDateTime before);
}
