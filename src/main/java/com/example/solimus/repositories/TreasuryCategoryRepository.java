package com.example.solimus.repositories;

import com.example.solimus.entities.TreasuryCategory;
import com.example.solimus.enums.TreasuryAccountType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TreasuryCategoryRepository extends JpaRepository<TreasuryCategory, Long> {

    List<TreasuryCategory> findBySyndicIdOrderBySystemDescNameAsc(Long syndicId);

    Optional<TreasuryCategory> findByIdAndSyndicId(Long id, Long syndicId);

    boolean existsBySyndicId(Long syndicId);

    boolean existsBySyndicIdAndNameIgnoreCase(Long syndicId, String name);

    boolean existsBySyndicIdAndNameIgnoreCaseAndIdNot(Long syndicId, String name, Long id);

    Optional<TreasuryCategory> findFirstBySyndicIdAndNatureOrderBySystemDescIdAsc(Long syndicId, TreasuryAccountType nature);
}
