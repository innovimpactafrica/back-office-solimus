package com.example.solimus.repositories;

import com.example.solimus.entities.ProviderInvoice;
import com.example.solimus.enums.ProviderInvoiceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface ProviderInvoiceRepository extends JpaRepository<ProviderInvoice, Long> {

    @EntityGraph(attributePaths = {"residence", "provider", "budgetItem", "interventionRequest"})
    Optional<ProviderInvoice> findByIdAndSyndicId(Long id, Long syndicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ProviderInvoice i WHERE i.id = :id")
    Optional<ProviderInvoice> findByIdForUpdate(@Param("id") Long id);

    Optional<ProviderInvoice> findFirstByInterventionRequestIdAndStatusNot(Long interventionId, ProviderInvoiceStatus status);

    @EntityGraph(attributePaths = {"residence", "provider", "budgetItem", "interventionRequest"})
    @Query("SELECT i FROM ProviderInvoice i WHERE i.syndic.id = :syndicId "
            + "AND (:status IS NULL OR i.status = :status) "
            + "AND (:residenceId IS NULL OR i.residence.id = :residenceId) "
            + "AND (:search IS NULL OR LOWER(i.supplierName) LIKE :search OR LOWER(i.invoiceNumber) LIKE :search "
            + "     OR LOWER(i.label) LIKE :search OR LOWER(i.reference) LIKE :search) "
            + "ORDER BY i.invoiceDate DESC, i.id DESC")
    Page<ProviderInvoice> search(@Param("syndicId") Long syndicId, @Param("status") ProviderInvoiceStatus status,
                                 @Param("residenceId") Long residenceId, @Param("search") String search,
                                 Pageable pageable);

    /** Reste à payer (factures non annulées) du syndic, éventuellement pour une résidence. */
    @Query("SELECT COALESCE(SUM(i.amount - i.paidAmount), 0) FROM ProviderInvoice i WHERE i.syndic.id = :syndicId "
            + "AND i.status IN (com.example.solimus.enums.ProviderInvoiceStatus.A_PAYER, "
            + "                 com.example.solimus.enums.ProviderInvoiceStatus.PARTIELLEMENT_PAYEE) "
            + "AND (:residenceId IS NULL OR i.residence.id = :residenceId)")
    BigDecimal sumRemaining(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);

    @Query("SELECT COUNT(i) FROM ProviderInvoice i WHERE i.syndic.id = :syndicId "
            + "AND i.status IN (com.example.solimus.enums.ProviderInvoiceStatus.A_PAYER, "
            + "                 com.example.solimus.enums.ProviderInvoiceStatus.PARTIELLEMENT_PAYEE) "
            + "AND (:residenceId IS NULL OR i.residence.id = :residenceId)")
    long countUnpaid(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);

    /**
     * Balance prestataires : une ligne par fournisseur (prestataire Solimus ou fournisseur externe).
     * [providerId, supplierName, Σ factures (mouvements crédit), Σ payé (mouvements débit)].
     */
    @Query("SELECT i.provider.id, i.supplierName, SUM(i.amount), SUM(i.paidAmount) FROM ProviderInvoice i "
            + "LEFT JOIN i.provider p "
            + "WHERE i.syndic.id = :syndicId AND i.status <> com.example.solimus.enums.ProviderInvoiceStatus.ANNULEE "
            + "AND (:residenceId IS NULL OR i.residence.id = :residenceId) "
            + "GROUP BY i.provider.id, i.supplierName ORDER BY i.supplierName")
    List<Object[]> balanceBySupplier(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);
}
