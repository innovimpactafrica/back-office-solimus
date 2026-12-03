package com.example.solimus.repositories;

import com.example.solimus.entities.TreasuryEntry;
import com.example.solimus.enums.TreasuryEntryCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface TreasuryEntryRepository extends JpaRepository<TreasuryEntry, Long> {

    boolean existsBySourceKey(String sourceKey);

    boolean existsByAccountId(Long accountId);

    /** [Σ débits, Σ crédits] d'un compte, toutes dates. */
    @Query("SELECT COALESCE(SUM(e.debit), 0), COALESCE(SUM(e.credit), 0) FROM TreasuryEntry e WHERE e.account.id = :accountId")
    List<Object[]> sumDebitCredit(@Param("accountId") Long accountId);

    /** [Σ débits, Σ crédits] d'un compte sur une période (bornes incluses). */
    @Query("SELECT COALESCE(SUM(e.debit), 0), COALESCE(SUM(e.credit), 0) FROM TreasuryEntry e "
            + "WHERE e.account.id = :accountId AND e.entryDate >= :from AND e.entryDate <= :to")
    List<Object[]> sumDebitCreditBetween(@Param("accountId") Long accountId, @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    @EntityGraph(attributePaths = {"residence", "coOwner", "provider", "providerInvoice", "budgetItem", "createdBy"})
    @Query("SELECT e FROM TreasuryEntry e WHERE e.account.id = :accountId "
            + "AND e.entryDate >= :from AND e.entryDate <= :to "
            + "AND (:category IS NULL OR e.category = :category) "
            + "AND (:search IS NULL OR LOWER(e.label) LIKE :search OR LOWER(e.beneficiary) LIKE :search "
            + "     OR LOWER(e.pieceNumber) LIKE :search OR LOWER(e.invoiceNumber) LIKE :search OR LOWER(e.reference) LIKE :search) "
            + "ORDER BY e.entryDate DESC, e.id DESC")
    Page<TreasuryEntry> search(@Param("accountId") Long accountId, @Param("from") LocalDate from,
                               @Param("to") LocalDate to, @Param("category") TreasuryEntryCategory category,
                               @Param("search") String search, Pageable pageable);

    @EntityGraph(attributePaths = {"account"})
    List<TreasuryEntry> findByProviderInvoiceIdOrderByEntryDateAscIdAsc(Long invoiceId);

    /** Toutes les transactions du syndic (tous comptes), filtrables par compte, catégorie de compte, résidence, poste. */
    @EntityGraph(attributePaths = {"account", "residence", "coOwner", "provider", "providerInvoice", "budgetItem", "createdBy"})
    @Query("SELECT e FROM TreasuryEntry e WHERE e.account.syndic.id = :syndicId "
            + "AND (:accountId IS NULL OR e.account.id = :accountId) "
            + "AND (:categoryId IS NULL OR e.account.category.id = :categoryId) "
            + "AND (:residenceId IS NULL OR e.residence.id = :residenceId) "
            + "AND (:budgetItemId IS NULL OR e.budgetItem.id = :budgetItemId) "
            + "AND e.entryDate >= :from AND e.entryDate <= :to "
            + "AND (:type IS NULL OR e.category = :type) "
            + "AND (:search IS NULL OR LOWER(e.label) LIKE :search OR LOWER(e.beneficiary) LIKE :search "
            + "     OR LOWER(e.pieceNumber) LIKE :search OR LOWER(e.invoiceNumber) LIKE :search OR LOWER(e.reference) LIKE :search) "
            + "ORDER BY e.entryDate DESC, e.id DESC")
    Page<TreasuryEntry> searchAll(@Param("syndicId") Long syndicId, @Param("accountId") Long accountId,
                                  @Param("categoryId") Long categoryId, @Param("residenceId") Long residenceId,
                                  @Param("budgetItemId") Long budgetItemId, @Param("from") LocalDate from,
                                  @Param("to") LocalDate to, @Param("type") TreasuryEntryCategory type,
                                  @Param("search") String search, Pageable pageable);

    /** [Σ débits, Σ crédits, nombre d'écritures] sur une période, tous comptes du syndic (mêmes filtres que searchAll). */
    @Query("SELECT COALESCE(SUM(e.debit), 0), COALESCE(SUM(e.credit), 0), COUNT(e) FROM TreasuryEntry e "
            + "WHERE e.account.syndic.id = :syndicId "
            + "AND (:accountId IS NULL OR e.account.id = :accountId) "
            + "AND (:categoryId IS NULL OR e.account.category.id = :categoryId) "
            + "AND (:residenceId IS NULL OR e.residence.id = :residenceId) "
            + "AND e.entryDate >= :from AND e.entryDate <= :to")
    List<Object[]> summarize(@Param("syndicId") Long syndicId, @Param("accountId") Long accountId,
                             @Param("categoryId") Long categoryId, @Param("residenceId") Long residenceId,
                             @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Écritures imputées aux postes d'un budget (pour l'export du budget). */
    @EntityGraph(attributePaths = {"account", "budgetItem"})
    @Query("SELECT e FROM TreasuryEntry e WHERE e.budgetItem.budget.id = :budgetId ORDER BY e.entryDate ASC, e.id ASC")
    List<TreasuryEntry> findByBudgetId(@Param("budgetId") Long budgetId);

    List<TreasuryEntry> findByTransferRef(String transferRef);

    /** Dépenses nettes imputées à un poste budgétaire (décaissements − éventuelles extournes). */
    @Query("SELECT COALESCE(SUM(e.credit - e.debit), 0) FROM TreasuryEntry e "
            + "WHERE e.budgetItem.id = :budgetItemId AND e.category IN :categories")
    BigDecimal sumNetOutflowByBudgetItemId(@Param("budgetItemId") Long budgetItemId,
                                           @Param("categories") List<TreasuryEntryCategory> categories);
}
