package com.example.solimus.repositories;

import com.example.solimus.entities.Signalement;
import com.example.solimus.enums.SignalementStatus;
import com.example.solimus.enums.UrgencyLevel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SignalementRepository extends JpaRepository<Signalement, Long> {

    // =========================================================================
    // CÔTÉ COPROPRIÉTAIRE
    // =========================================================================

    // Recherche paginée des signalements d'un copropriétaire, avec filtres optionnels
    // (search sur le titre, résidence, statut) — chaque filtre est ignoré s'il vaut null
    @Query("SELECT s FROM Signalement s WHERE s.owner.id = :ownerId " +
            "AND (:search IS NULL OR LOWER(s.title) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))) " +
            "AND (:residenceId IS NULL OR s.residence.id = :residenceId) " +
            "AND (:status IS NULL OR s.status = :status)")
    Page<Signalement> searchMySignalements(
            @Param("ownerId") Long ownerId,
            @Param("search") String search,
            @Param("residenceId") Long residenceId,
            @Param("status") SignalementStatus status,
            Pageable pageable);

    // =========================================================================
    // CÔTÉ LOCATAIRE
    // =========================================================================

    // Recherche paginée des signalements créés par un locataire, avec filtres optionnels
    // (search sur le titre, statut) — pas de filtre résidence, un locataire n'a qu'un seul bien
    @Query("SELECT s FROM Signalement s WHERE s.tenant.id = :tenantId " +
            "AND (:search IS NULL OR LOWER(s.title) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))) " +
            "AND (:status IS NULL OR s.status = :status)")
    Page<Signalement> searchMyTenantSignalements(
            @Param("tenantId") Long tenantId,
            @Param("search") String search,
            @Param("status") SignalementStatus status,
            Pageable pageable);

    // Compte les signalements créés par un locataire, avec un statut précis — utilisé par le dashboard d'accueil
    int countByTenantIdAndStatus(Long tenantId, SignalementStatus status);

    // =========================================================================
    // CÔTÉ SYNDIC
    // =========================================================================

    // Compte tous les signalements des résidences d'un syndic
    long countByResidenceSyndicId(Long syndicId);

    // Les N derniers signalements d'une résidence précise, du plus récent au plus ancien —
    // utilisé par le bloc "Derniers incidents" de la fiche détail résidence (admin)
    List<Signalement> findByResidenceIdOrderByCreatedAtDesc(Long residenceId, Pageable pageable);

    // Compte les signalements des résidences d'un syndic ayant un statut précis
    long countByResidenceSyndicIdAndStatus(Long syndicId, SignalementStatus status);

    // Recherche paginée des signalements d'un syndic, avec filtres optionnels
    // (search sur le titre, statut, résidence) — chaque filtre est ignoré s'il vaut null
    @Query("SELECT s FROM Signalement s WHERE s.residence.syndic.id = :syndicId " +
           "AND (:search IS NULL OR LOWER(s.title) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))) " +
           "AND (:status IS NULL OR s.status = :status) " +
           "AND (:residenceId IS NULL OR s.residence.id = :residenceId)")
    Page<Signalement> searchForSyndic(
            @Param("syndicId") Long syndicId,
            @Param("search") String search,
            @Param("status") SignalementStatus status,
            @Param("residenceId") Long residenceId,
            Pageable pageable);

    // Compte les signalements en attente (ni traités, ni transformés en travaux) pour un syndic,
    // toutes résidences confondues, tous niveaux d'urgence — pour l'alerte "Signalements en attente"
    // et la carte KPI "Signalements Ouverts" du tableau de bord
    @Query("SELECT COUNT(s) FROM Signalement s WHERE s.residence.syndic.id = :syndicId " +
           "AND s.status NOT IN (com.example.solimus.enums.SignalementStatus.RESOLVED, com.example.solimus.enums.SignalementStatus.CONVERTED_TO_WORK)")
    long countUnresolvedBySyndicId(@Param("syndicId") Long syndicId);

    // Même comptage, filtré sur une résidence précise — pour la carte KPI quand une résidence est sélectionnée
    @Query("SELECT COUNT(s) FROM Signalement s WHERE s.residence.id = :residenceId " +
           "AND s.status NOT IN (com.example.solimus.enums.SignalementStatus.RESOLVED, com.example.solimus.enums.SignalementStatus.CONVERTED_TO_WORK)")
    long countUnresolvedByResidenceId(@Param("residenceId") Long residenceId);

    // Compte les signalements ouverts ET urgents pour un syndic, toutes résidences confondues —
    // pour le sous-titre "X urgent(s)" de la carte KPI "Signalements Ouverts"
    @Query("SELECT COUNT(s) FROM Signalement s WHERE s.residence.syndic.id = :syndicId " +
           "AND s.status NOT IN (com.example.solimus.enums.SignalementStatus.RESOLVED, com.example.solimus.enums.SignalementStatus.CONVERTED_TO_WORK) " +
           "AND s.urgencyLevel = :urgency")
    long countUnresolvedBySyndicIdAndUrgencyLevel(@Param("syndicId") Long syndicId, @Param("urgency") UrgencyLevel urgency);

    // Même comptage urgent, filtré sur une résidence précise
    @Query("SELECT COUNT(s) FROM Signalement s WHERE s.residence.id = :residenceId " +
           "AND s.status NOT IN (com.example.solimus.enums.SignalementStatus.RESOLVED, com.example.solimus.enums.SignalementStatus.CONVERTED_TO_WORK) " +
           "AND s.urgencyLevel = :urgency")
    long countUnresolvedByResidenceIdAndUrgencyLevel(@Param("residenceId") Long residenceId, @Param("urgency") UrgencyLevel urgency);

    // Bien commun référencé ? (retrait d'un bien commun d'une résidence)
    boolean existsByCommonFacilityId(Long commonFacilityId);
}
