package com.example.solimus.repositories;

import com.example.solimus.entities.ProviderProfile;
import com.example.solimus.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProviderProfileRepository extends JpaRepository<ProviderProfile, Long> {

    Optional<ProviderProfile> findByUser(User user);

    Optional<ProviderProfile> findByUserId(Long userId);

    // On récupère tous les profils prestataires dont le compte (User) est ACTIVE et qui ont la spécialité demandée
    @Query("SELECT p FROM ProviderProfile p " +
            "WHERE p.specialty.id = :specialtyId " +
            "AND p.user.status = 'ACTIVE'")
    List<ProviderProfile> findActiveProvidersBySpecialty(@Param("specialtyId") Long specialtyId);

    // Nombre de prestataires ayant choisi cette spécialité — bloque sa suppression si > 0
    long countBySpecialtyId(Long specialtyId);

    /** Prestataires actifs (formulaire de facture du syndic), recherche sur nom, société, téléphone, email. */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"user", "specialty"})
    @org.springframework.data.jpa.repository.Query("SELECT pp FROM ProviderProfile pp JOIN pp.user u "
            + "WHERE u.status = com.example.solimus.enums.UserStatus.ACTIVE "
            + "AND (:specialtyId IS NULL OR pp.specialty.id = :specialtyId) "
            + "AND (:search IS NULL OR LOWER(u.firstName) LIKE :search OR LOWER(u.lastName) LIKE :search "
            + "     OR LOWER(pp.companyName) LIKE :search OR LOWER(u.phone) LIKE :search OR LOWER(u.email) LIKE :search) "
            + "ORDER BY u.lastName, u.firstName")
    org.springframework.data.domain.Page<ProviderProfile> searchActiveProviders(
            @org.springframework.data.repository.query.Param("search") String search,
            @org.springframework.data.repository.query.Param("specialtyId") Long specialtyId,
            org.springframework.data.domain.Pageable pageable);
}
