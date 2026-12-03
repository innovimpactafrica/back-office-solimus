package com.example.solimus.controllers;

import com.example.solimus.dtos.syndic.accounting.BalanceDTO;
import com.example.solimus.dtos.syndic.accounting.CoverageDTO;
import com.example.solimus.services.syndic.accounting.AccountingExportService;
import com.example.solimus.services.syndic.accounting.AccountingService;
import com.example.solimus.enums.ProofStatus;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/syndic/accounting")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_SYNDIC') and @planFeatureGuard.hasFeature('WALLET_MANAGEMENT')")
@Tag(name = "Syndic - Comptabilité", description = "Balances copropriétaires et prestataires, solde de couverture.")
public class SyndicAccountingController {

    private final AccountingService accountingService;
    private final AccountingExportService exportService;

    @Operation(summary = "Dashboard Finances : solde de couverture",
            description = "Trésorerie (somme des comptes actifs) + Impayés appels de charges − Factures prestataires à payer.")
    @GetMapping("/coverage")
    public ResponseEntity<CoverageDTO> coverage(
            @Parameter(description = "Résidence ; absent = toutes (avec résidence : seuls ses comptes dédiés)")
            @RequestParam(required = false) Long residenceId) {
        return ResponseEntity.ok(accountingService.coverage(residenceId));
    }

    @Operation(summary = "Balance copropriétaires",
            description = "N° compte (450-…), copropriétaire, Mouvements Débit (appelé), Mouvements Crédit (payé), Solde Débit (dû), Solde Crédit (avance).")
    @GetMapping("/balance/co-owners")
    public ResponseEntity<BalanceDTO> coOwnerBalance(@RequestParam(required = false) Long residenceId,
                                                     @RequestParam(required = false) String search) {
        return ResponseEntity.ok(accountingService.coOwnerBalance(residenceId, search));
    }

    @Operation(summary = "Balance prestataires",
            description = "N° compte (401-…), prestataire, Mouvements Débit (payé), Mouvements Crédit (facturé), Solde Débit (avance), Solde Crédit (reste à payer).")
    @GetMapping("/balance/providers")
    public ResponseEntity<BalanceDTO> providerBalance(@RequestParam(required = false) Long residenceId,
                                                      @RequestParam(required = false) String search) {
        return ResponseEntity.ok(accountingService.providerBalance(residenceId, search));
    }

    @Operation(summary = "Exporter le budget d'une résidence (prévu, réalisé, écart, % réalisation) en Excel ou PDF")
    @GetMapping("/exports/budget")
    public ResponseEntity<byte[]> exportBudget(
            @Parameter(description = "Résidence", required = true) @RequestParam Long residenceId,
            @Parameter(description = "Exercice ; absent = année en cours", example = "2026") @RequestParam(required = false) Integer year,
            @Parameter(description = "EXCEL ou PDF", required = true) @RequestParam String format) {
        return SyndicTreasuryController.download(exportService.exportBudget(AccountingExportService.Format.parse(format), residenceId, year));
    }

    @Operation(summary = "Exporter en PDF les preuves de paiement des travaux (prestataires)")
    @GetMapping("/exports/travaux-payment-proofs")
    public ResponseEntity<byte[]> exportTravauxPaymentProofs(
            @RequestParam(required = false) Long residenceId,
            @Parameter(description = "PENDING_VALIDATION, VALIDATED ou REJECTED ; absent = tous") @RequestParam(required = false) ProofStatus status,
            @Parameter(description = "Déposées à partir du (yyyy-MM-dd)") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Déposées jusqu'au (yyyy-MM-dd)") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return SyndicTreasuryController.download(exportService.exportTravauxPaymentProofsForSyndic(residenceId, status, from, to));
    }
}
