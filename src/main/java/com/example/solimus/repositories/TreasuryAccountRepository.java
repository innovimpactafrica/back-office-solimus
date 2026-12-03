package com.example.solimus.repositories;

import com.example.solimus.entities.TreasuryAccount;
import com.example.solimus.enums.TreasuryAccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TreasuryAccountRepository extends JpaRepository<TreasuryAccount, Long> {

    @EntityGraph(attributePaths = {"residence", "category"})
    List<TreasuryAccount> findBySyndicIdOrderByActiveDescNameAsc(Long syndicId);

    @EntityGraph(attributePaths = {"residence", "category"})
    Optional<TreasuryAccount> findByIdAndSyndicId(Long id, Long syndicId);

    boolean existsByCategoryId(Long categoryId);

    // Verrou : deux opérations simultanées sur un même compte ne passent jamais sous le solde disponible
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM TreasuryAccount a WHERE a.id = :id")
    Optional<TreasuryAccount> findByIdForUpdate(@Param("id") Long id);

    boolean existsBySyndicIdAndNameIgnoreCase(Long syndicId, String name);

    boolean existsBySyndicIdAndNameIgnoreCaseAndIdNot(Long syndicId, String name, Long id);

    long countBySyndicId(Long syndicId);

    Optional<TreasuryAccount> findFirstBySyndicIdAndActiveTrueAndDefaultForCollectionsTrueOrderByIdAsc(Long syndicId);

    Optional<TreasuryAccount> findFirstBySyndicIdAndActiveTrueAndDefaultForPaymentsTrueOrderByIdAsc(Long syndicId);

    Optional<TreasuryAccount> findFirstBySyndicIdAndActiveTrueAndTypeOrderByIdAsc(Long syndicId, TreasuryAccountType type);

    Optional<TreasuryAccount> findFirstBySyndicIdAndActiveTrueOrderByIdAsc(Long syndicId);

    @Modifying
    @Query("UPDATE TreasuryAccount a SET a.defaultForCollections = false WHERE a.syndic.id = :syndicId AND a.id <> :keepId")
    void clearDefaultForCollections(@Param("syndicId") Long syndicId, @Param("keepId") Long keepId);

    @Modifying
    @Query("UPDATE TreasuryAccount a SET a.defaultForPayments = false WHERE a.syndic.id = :syndicId AND a.id <> :keepId")
    void clearDefaultForPayments(@Param("syndicId") Long syndicId, @Param("keepId") Long keepId);
}
