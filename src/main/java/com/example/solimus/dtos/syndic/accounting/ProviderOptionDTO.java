package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Prestataire proposé dans le formulaire de facture (providerId). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProviderOptionDTO {
    private Long providerId;
    private String fullName;
    private String companyName;
    private String phone;
    private String email;
    private Long specialtyId;
    private String specialtyName;
}
