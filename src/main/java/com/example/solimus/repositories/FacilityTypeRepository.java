package com.example.solimus.repositories;

import com.example.solimus.entities.FacilityType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.example.solimus.enums.FacilityCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;


@Repository
public interface FacilityTypeRepository extends JpaRepository<FacilityType, Long> {

        boolean existsByNameIgnoreCaseAndSyndicId(String name, Long syndicId);

        // Catalogue propre à chaque syndic — jamais celui d'un autre
        Page<FacilityType> findBySyndicId(Long syndicId, Pageable pageable);

        // Pour vérifier qu'un syndic modifie/supprime bien un type qui lui appartient
        Optional<FacilityType> findByIdAndSyndicId(Long id, Long syndicId);

        // récupère les types d'équipements actifs du syndic connecté avec pagination
        Page<FacilityType> findBySyndicIdAndIsActiveTrue(Long syndicId, Pageable pageable);

        // Types actifs du syndic pas encore associés à la résidence (filtres optionnels)
        @Query("""
                SELECT ft FROM FacilityType ft
                WHERE ft.syndic.id = :syndicId
                  AND ft.isActive = true
                  AND (:category IS NULL OR ft.category = :category)
                  AND (CAST(:pattern AS String) IS NULL
                       OR LOWER(ft.name) LIKE CAST(:pattern AS String)
                       OR LOWER(COALESCE(ft.description, '')) LIKE CAST(:pattern AS String))
                  AND NOT EXISTS (SELECT cf.id FROM CommonFacility cf
                                  WHERE cf.residence.id = :residenceId AND cf.facilityType = ft)
                """)
        Page<FacilityType> findAssignableForResidence(@Param("syndicId") Long syndicId,
                                                      @Param("residenceId") Long residenceId,
                                                      @Param("category") FacilityCategory category,
                                                      @Param("pattern") String pattern,
                                                      Pageable pageable);
}
