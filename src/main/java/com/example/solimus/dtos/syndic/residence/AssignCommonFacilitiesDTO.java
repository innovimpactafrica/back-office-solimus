package com.example.solimus.dtos.syndic.residence;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Affectation, après création, d'un ou plusieurs biens communs (types du catalogue) à une résidence.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class AssignCommonFacilitiesDTO {

    @NotEmpty(message = "Sélectionnez au moins un bien commun")
    private List<@Valid AddFacilityDTO> facilities;
}
