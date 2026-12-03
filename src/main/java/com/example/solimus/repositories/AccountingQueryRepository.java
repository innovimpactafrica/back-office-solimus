package com.example.solimus.repositories;

import com.example.solimus.entities.ChargeCallItem;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

/** Requêtes de comptabilité copropriétaires (lecture seule) sur les appels de charges. */
public interface AccountingQueryRepository extends Repository<ChargeCallItem, Long> {

    /** Charges courantes : [coOwnerId, prénom, nom, Σ appelé (quote-part + pénalités), Σ payé]. */
    @Query("SELECT i.coOwner.id, i.coOwner.firstName, i.coOwner.lastName, "
            + "SUM(i.quotePart + COALESCE(i.penaltyAmount, 0)), SUM(COALESCE(i.paidAmount, 0)) "
            + "FROM ChargeCallItem i WHERE i.chargeCall.budget.residence.syndic.id = :syndicId "
            + "AND (:residenceId IS NULL OR i.chargeCall.budget.residence.id = :residenceId) "
            + "GROUP BY i.coOwner.id, i.coOwner.firstName, i.coOwner.lastName")
    List<Object[]> regularByCoOwner(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);

    /** Charges exceptionnelles (appels activés) : [coOwnerId, prénom, nom, Σ appelé, Σ payé]. */
    @Query("SELECT i.coOwner.id, i.coOwner.firstName, i.coOwner.lastName, "
            + "SUM(i.quotePart), SUM(COALESCE(i.paidAmount, 0)) "
            + "FROM ExceptionalCallItem i WHERE i.exceptionalCall.residence.syndic.id = :syndicId "
            + "AND i.exceptionalCall.status <> com.example.solimus.enums.ExceptionalCallStatus.DRAFT "
            + "AND (:residenceId IS NULL OR i.exceptionalCall.residence.id = :residenceId) "
            + "GROUP BY i.coOwner.id, i.coOwner.firstName, i.coOwner.lastName")
    List<Object[]> exceptionalByCoOwner(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);

    /** Reste dû des charges courantes non soldées. */
    @Query("SELECT COALESCE(SUM(i.quotePart + COALESCE(i.penaltyAmount, 0) - COALESCE(i.paidAmount, 0)), 0) "
            + "FROM ChargeCallItem i WHERE i.chargeCall.budget.residence.syndic.id = :syndicId "
            + "AND i.status <> com.example.solimus.enums.ChargeItemPaymentStatus.PAID "
            + "AND (:residenceId IS NULL OR i.chargeCall.budget.residence.id = :residenceId)")
    BigDecimal regularOutstanding(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);

    /** Reste dû des charges exceptionnelles non soldées (appels activés). */
    @Query("SELECT COALESCE(SUM(i.quotePart - COALESCE(i.paidAmount, 0)), 0) "
            + "FROM ExceptionalCallItem i WHERE i.exceptionalCall.residence.syndic.id = :syndicId "
            + "AND i.exceptionalCall.status <> com.example.solimus.enums.ExceptionalCallStatus.DRAFT "
            + "AND i.status <> com.example.solimus.enums.ChargeItemPaymentStatus.PAID "
            + "AND (:residenceId IS NULL OR i.exceptionalCall.residence.id = :residenceId)")
    BigDecimal exceptionalOutstanding(@Param("syndicId") Long syndicId, @Param("residenceId") Long residenceId);
}
