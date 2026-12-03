package com.example.solimus.controllers;

import com.example.solimus.dtos.syndic.accounting.PayInvoiceRequestDTO;
import com.example.solimus.dtos.syndic.accounting.ProviderInvoiceDTO;
import com.example.solimus.dtos.syndic.accounting.ProviderInvoicePageDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryEntryDTO;
import com.example.solimus.enums.ProviderInvoiceStatus;
import com.example.solimus.services.syndic.accounting.ProviderInvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/syndic/provider-invoices")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_SYNDIC') and @planFeatureGuard.hasFeature('WALLET_MANAGEMENT')")
@Tag(name = "Syndic - Factures prestataires",
        description = "Enregistrement des factures, bouton « Payer » (décaissement sur un compte de trésorerie).")
public class SyndicProviderInvoiceController {

    private final ProviderInvoiceService invoiceService;

    @Operation(summary = "Lister les factures (avec le total restant à payer)")
    @GetMapping
    public ResponseEntity<ProviderInvoicePageDTO> list(
            @Parameter(description = "A_PAYER, PARTIELLEMENT_PAYEE, PAYEE ou ANNULEE") @RequestParam(required = false) ProviderInvoiceStatus status,
            @RequestParam(required = false) Long residenceId,
            @Parameter(description = "Fournisseur, N° facture, libellé ou référence FAC-…") @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(invoiceService.list(status, residenceId, search, page, size));
    }

    @Operation(summary = "Enregistrer une facture prestataire",
            description = "providerId (prestataire Solimus) ou supplierName (fournisseur externe) obligatoire.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProviderInvoiceDTO> create(
            @RequestParam(required = false) Long providerId,
            @RequestParam(required = false) String supplierName,
            @Parameter(required = true) @RequestParam String invoiceNumber,
            @Parameter(description = "Date de facture (yyyy-MM-dd), aujourd'hui par défaut")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate invoiceDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate,
            @Parameter(required = true) @RequestParam String label,
            @Parameter(description = "Montant TTC (FCFA)", required = true) @RequestParam BigDecimal amount,
            @RequestParam(required = false) Long residenceId,
            @RequestParam(required = false) Long budgetItemId,
            @RequestPart(value = "document", required = false) MultipartFile document) {
        return ResponseEntity.status(HttpStatus.CREATED).body(invoiceService.create(providerId, supplierName, invoiceNumber,
                invoiceDate, dueDate, label, amount, residenceId, budgetItemId, document));
    }

    @Operation(summary = "Prestataires de la plateforme (pour remplir providerId dans le formulaire de facture)",
            description = "Prestataires actifs ; recherche sur nom, société, téléphone ou email. Fournisseur externe : supplierName.")
    @GetMapping("/providers")
    public ResponseEntity<org.springframework.data.domain.Page<com.example.solimus.dtos.syndic.accounting.ProviderOptionDTO>> providers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(invoiceService.searchProviders(search, specialtyId, page, size));
    }

    @Operation(summary = "Détail d'une facture")
    @GetMapping("/{invoiceId}")
    public ResponseEntity<ProviderInvoiceDTO> get(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(invoiceService.get(invoiceId));
    }

    @Operation(summary = "Paiements enregistrés sur une facture (écritures de trésorerie)")
    @GetMapping("/{invoiceId}/payments")
    public ResponseEntity<List<TreasuryEntryDTO>> payments(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(invoiceService.payments(invoiceId));
    }

    @Operation(summary = "Payer une facture (bouton « Payer »)",
            description = "Décaissement sur le compte choisi ; montant = reste à payer par défaut, paiement partiel possible.")
    @PostMapping("/{invoiceId}/pay")
    public ResponseEntity<ProviderInvoiceDTO> pay(@PathVariable Long invoiceId, @Valid @RequestBody PayInvoiceRequestDTO body) {
        return ResponseEntity.ok(invoiceService.pay(invoiceId, body));
    }

    @Operation(summary = "Annuler une facture saisie par erreur (aucun paiement rattaché)")
    @PatchMapping("/{invoiceId}/cancel")
    public ResponseEntity<ProviderInvoiceDTO> cancel(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(invoiceService.cancel(invoiceId));
    }
}
