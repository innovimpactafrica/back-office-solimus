package com.example.solimus.controllers;

import com.example.solimus.dtos.syndic.accounting.BalancesByCategoryDTO;
import com.example.solimus.dtos.syndic.accounting.ExpenseResultDTO;
import com.example.solimus.dtos.syndic.accounting.InternalTransferRequestDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryCategoryDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryCategoryRequestDTO;
import com.example.solimus.services.syndic.accounting.AccountingExportService;
import org.springframework.data.domain.Page;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import com.example.solimus.dtos.syndic.accounting.InternalTransferResultDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountRequestDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountsOverviewDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryEntryDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryEntryPageDTO;
import com.example.solimus.enums.TreasuryAccountType;
import com.example.solimus.enums.TreasuryEntryCategory;
import com.example.solimus.services.syndic.accounting.TreasuryService;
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
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/syndic/treasury")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_SYNDIC') and @planFeatureGuard.hasFeature('WALLET_MANAGEMENT')")
@Tag(name = "Syndic - Trésorerie (wallets)",
        description = "Comptes de trésorerie (Banque, Caisse, Orange Money, Wave…), journal des écritures, opérations, "
                + "virements internes. Débit = encaissement, Crédit = décaissement.")
public class SyndicTreasuryController {

    private final TreasuryService treasuryService;
    private final AccountingExportService exportService;

    // ===== Paramètres : comptes =====

    @Operation(summary = "Listes des formulaires : natures de compte (accountTypes) et types d'opération d'encaissement",
            description = "Les catégories de compte (Banque, Caisse, OM, Wave + celles ajoutées) : GET /categories.")
    @GetMapping("/options")
    public ResponseEntity<Map<String, Object>> options() {
        return ResponseEntity.ok(Map.of(
                "accountTypes", Arrays.stream(TreasuryAccountType.values())
                        .map(t -> Map.of("code", t.name(), "label", t.getLabel())).toList(),
                "operationCategories", List.of(TreasuryEntryCategory.APPROVISIONNEMENT, TreasuryEntryCategory.AUTRE_ENCAISSEMENT).stream()
                        .map(c -> Map.of("code", c.name(), "label", c.getLabel(), "inflow", c.isInflow())).toList()));
    }

    @Operation(summary = "Lister mes comptes de trésorerie, avec soldes et trésorerie totale")
    @GetMapping("/accounts")
    public ResponseEntity<TreasuryAccountsOverviewDTO> listAccounts() {
        return ResponseEntity.ok(treasuryService.listAccounts());
    }

    @Operation(summary = "Créer un compte de trésorerie",
            description = "Le premier compte créé devient le compte par défaut des encaissements et des paiements automatiques.")
    @PostMapping("/accounts")
    public ResponseEntity<TreasuryAccountDTO> createAccount(@Valid @RequestBody TreasuryAccountRequestDTO body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(treasuryService.createAccount(body));
    }

    @Operation(summary = "Détail d'un compte (solde, totaux)")
    @GetMapping("/accounts/{accountId}")
    public ResponseEntity<TreasuryAccountDTO> getAccount(@PathVariable Long accountId) {
        return ResponseEntity.ok(treasuryService.getAccount(accountId));
    }

    @Operation(summary = "Modifier un compte (seuls les champs envoyés changent ; active=false pour le clôturer)")
    @PutMapping("/accounts/{accountId}")
    public ResponseEntity<TreasuryAccountDTO> updateAccount(@PathVariable Long accountId,
                                                            @Valid @RequestBody TreasuryAccountRequestDTO body) {
        return ResponseEntity.ok(treasuryService.updateAccount(accountId, body));
    }

    @Operation(summary = "Supprimer un compte sans aucune écriture (sinon : le désactiver)")
    @DeleteMapping("/accounts/{accountId}")
    public ResponseEntity<Void> deleteAccount(@PathVariable Long accountId) {
        treasuryService.deleteAccount(accountId);
        return ResponseEntity.noContent().build();
    }

    // ===== Journal et opérations =====

    @Operation(summary = "Journal d'un compte (écritures, totaux de la période, solde)")
    @GetMapping("/accounts/{accountId}/entries")
    public ResponseEntity<TreasuryEntryPageDTO> entries(
            @PathVariable Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Parameter(description = "Filtre par type d'écriture") @RequestParam(required = false) TreasuryEntryCategory category,
            @Parameter(description = "Libellé, bénéficiaire, N° pièce, N° facture ou référence") @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(treasuryService.listEntries(accountId, from, to, category, search, page, size));
    }

    @Operation(summary = "Enregistrer un encaissement sur un compte (recharge du compte ou autre encaissement)",
            description = "category : APPROVISIONNEMENT (recharger le compte : Wave, OM, caisse…) ou AUTRE_ENCAISSEMENT. "
                    + "Les dépenses : POST /expenses (poste budgétaire obligatoire).")
    @PostMapping(value = "/accounts/{accountId}/operations", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TreasuryEntryDTO> recordOperation(
            @PathVariable Long accountId,
            @RequestParam TreasuryEntryCategory category,
            @Parameter(description = "Montant (FCFA)", required = true) @RequestParam BigDecimal amount,
            @Parameter(description = "Libellé de l'opération", required = true) @RequestParam String label,
            @Parameter(description = "Date (yyyy-MM-dd), aujourd'hui par défaut")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate entryDate,
            @Parameter(description = "N° pièce ; attribué automatiquement (PC-2026-000001) si vide")
            @RequestParam(required = false) String pieceNumber,
            @RequestParam(required = false) String invoiceNumber,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) String beneficiary,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate,
            @RequestParam(required = false) Long residenceId,
            @RequestParam(required = false) Long budgetItemId,
            @Parameter(description = "Justificatif PDF, JPG ou PNG (5 Mo max), facultatif")
            @RequestPart(value = "document", required = false) MultipartFile document) {
        return ResponseEntity.status(HttpStatus.CREATED).body(treasuryService.recordOperation(accountId, category, amount,
                entryDate, label, pieceNumber, invoiceNumber, reference, beneficiary, dueDate, residenceId, budgetItemId, document));
    }

    @Operation(summary = "Virement interne entre deux comptes (ex. retrait banque → versement caisse)")
    @PostMapping("/transfers")
    public ResponseEntity<InternalTransferResultDTO> transfer(@Valid @RequestBody InternalTransferRequestDTO body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(treasuryService.transfer(body));
    }

    @Operation(summary = "Extourner une opération manuelle ou un virement interne (annulation tracée)",
            description = "Crée l'écriture inverse ; l'écriture d'origine reste visible. Les écritures automatiques se "
                    + "corrigent depuis leur module (preuves de paiement, factures).")
    @PostMapping("/entries/{entryId}/reverse")
    public ResponseEntity<List<TreasuryEntryDTO>> reverse(@PathVariable Long entryId,
                                                          @RequestParam(required = false) String reason) {
        return ResponseEntity.status(HttpStatus.CREATED).body(treasuryService.reverse(entryId, reason));
    }

    // ===== Catégories de comptes (paramétrables) =====

    @Operation(summary = "Lister les catégories de comptes avec le solde de chacune",
            description = "Banque, Caisse, Orange Money et Wave existent par défaut (system=true) ; le syndic peut en ajouter.")
    @GetMapping("/categories")
    public ResponseEntity<List<TreasuryCategoryDTO>> categories() {
        return ResponseEntity.ok(treasuryService.listCategories());
    }

    @Operation(summary = "Ajouter une catégorie de compte (ex. Free Money, Coffre-fort)")
    @PostMapping("/categories")
    public ResponseEntity<TreasuryCategoryDTO> createCategory(@Valid @RequestBody TreasuryCategoryRequestDTO body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(treasuryService.createCategory(body));
    }

    @Operation(summary = "Modifier une catégorie (renommer, changer la nature d'une catégorie ajoutée, désactiver)")
    @PutMapping("/categories/{categoryId}")
    public ResponseEntity<TreasuryCategoryDTO> updateCategory(@PathVariable Long categoryId,
                                                              @Valid @RequestBody TreasuryCategoryRequestDTO body) {
        return ResponseEntity.ok(treasuryService.updateCategory(categoryId, body));
    }

    @Operation(summary = "Supprimer une catégorie ajoutée et inutilisée (les catégories par défaut ne se suppriment pas)")
    @DeleteMapping("/categories/{categoryId}")
    public ResponseEntity<Void> deleteCategory(@PathVariable Long categoryId) {
        treasuryService.deleteCategory(categoryId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "État des wallets : solde total (trésorerie) et solde par catégorie (Banque, Caisse, OM, Wave…)")
    @GetMapping("/balances-by-category")
    public ResponseEntity<BalancesByCategoryDTO> balancesByCategory(
            @Parameter(description = "Résidence : seuls ses comptes dédiés ; absent = tous les comptes")
            @RequestParam(required = false) Long residenceId) {
        return ResponseEntity.ok(treasuryService.balancesByCategory(residenceId));
    }

    // ===== Dépense : compte + poste budgétaire =====

    @Operation(summary = "Enregistrer une dépense (sur un compte ET un poste budgétaire)",
            description = "Sortie d'argent du compte choisi, imputée au poste budgétaire choisi : le solde du compte baisse, le "
                    + "réalisé du budget augmente, et la dépense apparaît dans les transactions du compte. Budget ACTIF obligatoire ; "
                    + "un compte dédié à une résidence ne paie que ses dépenses ; solde suffisant (sauf BANQUE). "
                    + "Un dépassement du poste est accepté et signalé (overBudget, warning).")
    @PostMapping(value = "/expenses", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExpenseResultDTO> recordExpense(
            @Parameter(description = "Compte de trésorerie qui paie", required = true) @RequestParam Long treasuryAccountId,
            @Parameter(description = "Poste budgétaire imputé", required = true) @RequestParam Long budgetItemId,
            @Parameter(description = "Montant (FCFA)", required = true) @RequestParam BigDecimal amount,
            @Parameter(description = "Libellé", required = true) @RequestParam String label,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate entryDate,
            @RequestParam(required = false) String pieceNumber,
            @RequestParam(required = false) String invoiceNumber,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) String beneficiary,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate,
            @RequestPart(value = "document", required = false) MultipartFile document) {
        return ResponseEntity.status(HttpStatus.CREATED).body(treasuryService.recordExpense(treasuryAccountId, budgetItemId,
                amount, entryDate, label, pieceNumber, invoiceNumber, reference, beneficiary, dueDate, document));
    }

    // ===== Toutes les transactions (tous comptes) et export =====

    @Operation(summary = "Toutes les transactions du syndic (tous comptes), filtrables")
    @GetMapping("/entries")
    public ResponseEntity<Page<TreasuryEntryDTO>> allEntries(
            @RequestParam(required = false) Long accountId,
            @Parameter(description = "Catégorie de compte (Banque, Caisse, OM, Wave…)") @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long residenceId,
            @RequestParam(required = false) Long budgetItemId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Parameter(description = "Type d'écriture") @RequestParam(required = false) TreasuryEntryCategory type,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(treasuryService.listAllEntries(accountId, categoryId, residenceId, budgetItemId, from, to,
                type, search, page, size));
    }

    @Operation(summary = "Entrées / sorties sur une période (défaut : mois en cours), calculées en base",
            description = "totalIn = Σ débits, totalOut = Σ crédits, net, nombre d'écritures, solde actuel du périmètre.")
    @GetMapping("/summary")
    public ResponseEntity<com.example.solimus.dtos.syndic.accounting.TreasurySummaryDTO> summary(
            @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long residenceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(treasuryService.summary(accountId, categoryId, residenceId, from, to));
    }

    @Operation(summary = "Exporter les transactions en Excel ou PDF (mêmes filtres que GET /entries)")
    @GetMapping("/entries/export")
    public ResponseEntity<byte[]> exportEntries(
            @Parameter(description = "EXCEL ou PDF", required = true) @RequestParam String format,
            @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long residenceId,
            @RequestParam(required = false) Long budgetItemId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TreasuryEntryCategory type,
            @RequestParam(required = false) String search) {
        return download(exportService.exportTransactions(AccountingExportService.Format.parse(format), accountId, categoryId,
                residenceId, budgetItemId, from, to, type, search));
    }

    static ResponseEntity<byte[]> download(AccountingExportService.ExportFile file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.fileName()).build());
        return ResponseEntity.ok().headers(headers).body(file.content());
    }
}
