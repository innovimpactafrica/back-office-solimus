package com.example.solimus.controllers;

import com.example.solimus.dtos.admin.wallet.ProviderWalletSettingsDTO;
import com.example.solimus.dtos.auth.ErrorResponseDTO;
import com.example.solimus.services.provider.wallet.ProviderWalletSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/wallet/provider-settings")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
@Tag(name = "Admin - Réglages du wallet prestataire",
        description = "Recharge (montants, Wave / Orange Money, preuve), solde minimum pour voir les demandes, commission sur les travaux. "
                + "Réservé à l'admin Solimus : le syndic ne règle rien ici.")
public class AdminProviderWalletSettingsController {

    private final ProviderWalletSettingsService settingsService;

    @Operation(summary = "Réglages du wallet prestataire en vigueur")
    @GetMapping
    public ResponseEntity<ProviderWalletSettingsDTO> get() {
        return ResponseEntity.ok(settingsService.get());
    }

    @Operation(summary = "Modifier les réglages du wallet prestataire",
            description = "Seuls les champs envoyés sont modifiés. Effet immédiat pour tous les prestataires.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Réglages enregistrés"),
            @ApiResponse(responseCode = "400", description = "Valeur invalide (min > max, aucun moyen de recharge ouvert…)",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDTO.class)))
    })
    @PutMapping
    public ResponseEntity<ProviderWalletSettingsDTO> update(@Valid @RequestBody ProviderWalletSettingsDTO dto) {
        return ResponseEntity.ok(settingsService.update(dto));
    }
}
