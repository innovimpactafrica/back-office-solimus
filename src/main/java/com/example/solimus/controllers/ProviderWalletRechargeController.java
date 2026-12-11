package com.example.solimus.controllers;

import com.example.solimus.dtos.provider.wallet.recharge.ProviderWalletRechargeDTO;
import com.example.solimus.dtos.provider.wallet.recharge.RechargeInfoDTO;
import com.example.solimus.enums.OffPlatformPaymentMethod;
import com.example.solimus.enums.ProofStatus;
import com.example.solimus.services.provider.wallet.ProviderWalletRechargeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/provider/wallet/recharges")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_PRESTATAIRE')")
@Tag(name = "Prestataire - Recharge du compte",
        description = "Recharger son wallet : par Wave / Orange Money (crédit automatique dès le paiement confirmé), "
                + "ou en payant hors application puis en envoyant la preuve (Solimus valide et crédite).")
public class ProviderWalletRechargeController {

    private final ProviderWalletRechargeService rechargeService;
    private final com.example.solimus.services.payment.MobileMoneyPaymentService mobileMoneyPaymentService;

    @Operation(summary = "Recharger mon wallet avec Wave ou Orange Money",
            description = "Paiement direct via TouchPay GU. Wave : ouvrir payment_url de la réponse. Orange Money : valider la "
                    + "demande reçue sur le téléphone. Dès que le paiement est confirmé, le montant payé est crédité sur le wallet "
                    + "(automatique, sans validation de l'admin). Suivi : GET /api/provider/wallet/recharges (statut de la référence RCW-…). "
                    + "Moyens ouverts et montants min / max : GET /api/provider/wallet/recharges/info.")
    @io.swagger.v3.oas.annotations.responses.ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Paiement lancé (reference RCW-…, payment_url pour Wave)"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Montant hors limites, moyen fermé par l'admin ou numéro invalide"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Wave / Orange Money a refusé ou n'a pas répondu (rien n'est crédité)")
    })
    @PostMapping("/mobile-money")
    public ResponseEntity<com.example.solimus.dtos.payment.MobileMoneyPaymentResponseDTO> rechargeWithMobileMoney(
            @Parameter(description = "WAVE ou ORANGE_MONEY", required = true)
            @RequestParam com.example.solimus.enums.MobileMoneyOperator operator,
            @Parameter(description = "Numéro Wave / Orange Money à débiter (9 chiffres) — défaut : téléphone du profil")
            @RequestParam(required = false) String phoneNumber,
            @jakarta.validation.Valid @RequestBody com.example.solimus.dtos.payment.MobileMoneyWalletRechargeDTO body) {
        // Contrôles avant de créer la tentative : service configuré, numéro et URLs de retour valides
        mobileMoneyPaymentService.preflight(phoneNumber, body.getReturnUrl(), body.getCancelUrl());
        OffPlatformPaymentMethod method = operator == com.example.solimus.enums.MobileMoneyOperator.WAVE
                ? OffPlatformPaymentMethod.WAVE : OffPlatformPaymentMethod.ORANGE_MONEY;
        String reference = rechargeService.createOnlineRecharge(body.getAmount(), method).getReference();
        var request = com.example.solimus.dtos.payment.MobileMoneyPaymentRequestDTO.builder().phoneNumber(phoneNumber).build();
        request.setReturnUrl(body.getReturnUrl());
        request.setCancelUrl(body.getCancelUrl());
        return ResponseEntity.ok(mobileMoneyPaymentService.initiatePayment(reference, operator, request));
    }

    @Operation(summary = "Écran de recharge : solde, montant manquant pour voir les demandes, instructions de paiement")
    @GetMapping("/info")
    public ResponseEntity<RechargeInfoDTO> info() {
        return ResponseEntity.ok(rechargeService.getInfo());
    }

    @Operation(summary = "Envoyer une preuve de recharge",
            description = "Après avoir payé Solimus hors application. Le wallet est crédité quand Solimus valide la preuve. "
                    + "Montant entier en FCFA, entre le minimum et le maximum de /info ; 3 recharges en attente au plus.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProviderWalletRechargeDTO> submit(
            @Parameter(description = "Montant payé (FCFA)", required = true) @RequestParam BigDecimal amount,
            @Parameter(description = "Description (3 à 1000 caractères), ex. « Wave du 23/11, réf. TX123 »", required = true)
            @RequestParam String description,
            @Parameter(description = "VIREMENT, ESPECES, CHEQUE, WAVE, ORANGE_MONEY ou AUTRE (défaut AUTRE)")
            @RequestParam(required = false) OffPlatformPaymentMethod paymentMethod,
            @Parameter(description = "Date du paiement (yyyy-MM-dd), pas dans le futur ; aujourd'hui par défaut")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
            @Parameter(description = "Justificatif : PDF, JPG ou PNG, 5 Mo maximum", required = true)
            @RequestPart("document") MultipartFile document) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(rechargeService.submit(amount, paymentMethod, paymentDate, description, document));
    }

    @Operation(summary = "Mes recharges (plus récentes d'abord)")
    @GetMapping
    public ResponseEntity<Page<ProviderWalletRechargeDTO>> myRecharges(
            @Parameter(description = "PENDING_VALIDATION, VALIDATED ou REJECTED ; toutes si absent")
            @RequestParam(required = false) ProofStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(rechargeService.getMyRecharges(status, page, size));
    }
}
