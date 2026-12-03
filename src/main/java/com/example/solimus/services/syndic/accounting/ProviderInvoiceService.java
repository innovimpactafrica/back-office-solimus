package com.example.solimus.services.syndic.accounting;

import com.example.solimus.dtos.syndic.accounting.PayInvoiceRequestDTO;
import com.example.solimus.dtos.syndic.accounting.ProviderInvoiceDTO;
import com.example.solimus.dtos.syndic.accounting.ProviderInvoicePageDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryEntryDTO;
import com.example.solimus.entities.BudgetItem;
import com.example.solimus.entities.InterventionRequest;
import com.example.solimus.entities.ProviderInvoice;
import com.example.solimus.entities.Residence;
import com.example.solimus.entities.TreasuryAccount;
import com.example.solimus.entities.TreasuryEntry;
import com.example.solimus.entities.User;
import com.example.solimus.enums.ERole;
import com.example.solimus.enums.ProviderInvoiceStatus;
import com.example.solimus.enums.TreasuryEntryCategory;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.exceptions.ResourceNotFoundException;
import com.example.solimus.repositories.ProviderInvoiceRepository;
import com.example.solimus.repositories.TreasuryEntryRepository;
import com.example.solimus.repositories.UserRepository;
import com.example.solimus.services.shared.PaymentProofDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Module Factures prestataires.
 * <ul>
 *   <li>Enregistrement d'une facture : prestataire Solimus ou fournisseur externe, montant, échéance, poste
 *       budgétaire éventuel, justificatif.</li>
 *   <li>Bouton « Payer » : écriture de décaissement sur le compte de trésorerie choisi (paiement partiel possible) ;
 *       la facture passe « Partiellement payée » puis « Payée ».</li>
 *   <li>Travaux payés par le syndic (preuve confirmée par le prestataire) : la facture des travaux est créée
 *       au besoin et le paiement y est enregistré automatiquement.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderInvoiceService {

    private static final int MAX_PAGE_SIZE = 200;

    private final ProviderInvoiceRepository invoiceRepository;
    private final TreasuryEntryRepository entryRepository;
    private final TreasuryService treasuryService;
    private final UserRepository userRepository;
    private final PaymentProofDocumentService documentService;
    private final com.example.solimus.repositories.ProviderProfileRepository providerProfileRepository;

    @Transactional(readOnly = true)
    public ProviderInvoicePageDTO list(ProviderInvoiceStatus status, Long residenceId, String search, int page, int size) {
        User syndic = treasuryService.currentUser();
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return ProviderInvoicePageDTO.builder()
                .totalRemaining(invoiceRepository.sumRemaining(syndic.getId(), residenceId))
                .unpaidCount(invoiceRepository.countUnpaid(syndic.getId(), residenceId))
                .invoices(invoiceRepository.search(syndic.getId(), status, residenceId, pattern,
                                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE)))
                        .map(this::toDto))
                .build();
    }

    /** Prestataires actifs de la plateforme, pour choisir providerId dans le formulaire de facture. */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<com.example.solimus.dtos.syndic.accounting.ProviderOptionDTO> searchProviders(
            String search, Long specialtyId, int page, int size) {
        treasuryService.currentUser();
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return providerProfileRepository.searchActiveProviders(pattern, specialtyId,
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50)))
                .map(pp -> com.example.solimus.dtos.syndic.accounting.ProviderOptionDTO.builder()
                        .providerId(pp.getUser().getId())
                        .fullName(TreasuryService.fullName(pp.getUser()))
                        .companyName(pp.getCompanyName())
                        .phone(pp.getUser().getPhone())
                        .email(pp.getUser().getEmail())
                        .specialtyId(pp.getSpecialty() != null ? pp.getSpecialty().getId() : null)
                        .specialtyName(pp.getSpecialty() != null ? pp.getSpecialty().getName() : null)
                        .build());
    }

    @Transactional(readOnly = true)
    public ProviderInvoiceDTO get(Long id) {
        return toDto(owned(treasuryService.currentUser(), id));
    }

    @Transactional(readOnly = true)
    public List<TreasuryEntryDTO> payments(Long id) {
        owned(treasuryService.currentUser(), id);
        return entryRepository.findByProviderInvoiceIdOrderByEntryDateAscIdAsc(id).stream()
                .map(treasuryService::toDto).toList();
    }

    @Transactional
    public ProviderInvoiceDTO create(Long providerId, String supplierName, String invoiceNumber, LocalDate invoiceDate,
                                     LocalDate dueDate, String label, BigDecimal amount, Long residenceId,
                                     Long budgetItemId, MultipartFile document) {
        User syndic = treasuryService.currentUser();
        User provider = null;
        if (providerId != null) {
            provider = userRepository.findById(providerId)
                    .orElseThrow(() -> new ResourceNotFoundException("Prestataire introuvable"));
            if (provider.getRole() == null || provider.getRole().getName() != ERole.ROLE_PRESTATAIRE) {
                throw new BadRequestException("Cet utilisateur n'est pas un prestataire");
            }
        }
        String supplier = TreasuryService.trimToNull(supplierName);
        if (supplier == null) {
            if (provider == null) {
                throw new BadRequestException("Indiquez le prestataire (providerId) ou le nom du fournisseur (supplierName)");
            }
            supplier = TreasuryService.fullName(provider);
        }
        String number = TreasuryService.trimToNull(invoiceNumber);
        if (number == null) throw new BadRequestException("Le numéro de facture est obligatoire");
        if (amount == null || amount.signum() <= 0) throw new BadRequestException("Le montant de la facture doit être positif");
        String cleanLabel = TreasuryService.trimToNull(label);
        if (cleanLabel == null) throw new BadRequestException("Le libellé de la facture est obligatoire");
        LocalDate date = invoiceDate != null ? invoiceDate : LocalDate.now();
        if (dueDate != null && dueDate.isBefore(date)) {
            throw new BadRequestException("La date d'échéance ne peut pas précéder la date de facture");
        }

        Residence residence = residenceId != null ? treasuryService.ownedResidence(syndic, residenceId) : null;
        BudgetItem budgetItem = null;
        if (budgetItemId != null) {
            budgetItem = treasuryService.ownedBudgetItem(syndic, budgetItemId);
            residence = budgetItem.getBudget().getResidence();
        }
        String documentKey = null;
        String documentName = null;
        if (document != null && !document.isEmpty()) {
            var stored = documentService.store(document);
            documentKey = stored.key();
            documentName = stored.originalName();
        }
        ProviderInvoice invoice = ProviderInvoice.builder()
                .syndic(syndic).residence(residence).provider(provider).supplierName(TreasuryService.truncate(supplier))
                .invoiceNumber(number).invoiceDate(date).dueDate(dueDate).label(TreasuryService.truncate(cleanLabel))
                .amount(amount).paidAmount(BigDecimal.ZERO).status(ProviderInvoiceStatus.A_PAYER)
                .budgetItem(budgetItem).documentKey(documentKey).documentName(documentName)
                .build();
        return toDto(assignReference(invoice));
    }

    /** Annulation d'une facture saisie par erreur, tant qu'aucun paiement n'y est rattaché. */
    @Transactional
    public ProviderInvoiceDTO cancel(Long id) {
        User syndic = treasuryService.currentUser();
        owned(syndic, id);
        ProviderInvoice invoice = invoiceRepository.findByIdForUpdate(id).orElseThrow();
        if (invoice.getPaidAmount() != null && invoice.getPaidAmount().signum() > 0) {
            throw new BadRequestException("Cette facture a déjà des paiements : elle ne peut plus être annulée");
        }
        invoice.setStatus(ProviderInvoiceStatus.ANNULEE);
        return toDto(invoiceRepository.save(invoice));
    }

    /** Bouton « Payer » : décaissement sur le compte choisi, montant = reste à payer par défaut. */
    @Transactional
    public ProviderInvoiceDTO pay(Long id, PayInvoiceRequestDTO dto) {
        User syndic = treasuryService.currentUser();
        owned(syndic, id);
        ProviderInvoice invoice = invoiceRepository.findByIdForUpdate(id).orElseThrow();
        if (invoice.getStatus() == ProviderInvoiceStatus.ANNULEE || invoice.getStatus() == ProviderInvoiceStatus.PAYEE) {
            throw new BadRequestException("Facture " + invoice.getStatus().getLabel().toLowerCase(Locale.ROOT) + " : aucun paiement possible");
        }
        BigDecimal remaining = invoice.getRemainingAmount();
        BigDecimal amount = dto.getAmount() != null ? dto.getAmount() : remaining;
        if (amount.compareTo(remaining) > 0) {
            throw new BadRequestException("Le montant dépasse le reste à payer (" + remaining.toPlainString() + " FCFA)");
        }
        TreasuryAccount account = treasuryService.resolvePaymentAccount(syndic, dto.getTreasuryAccountId());
        TreasuryEntry entry = TreasuryEntry.builder()
                .entryDate(dto.getEntryDate() != null ? dto.getEntryDate() : LocalDate.now())
                .pieceNumber(TreasuryService.trimToNull(dto.getPieceNumber()))
                .invoiceNumber(invoice.getInvoiceNumber())
                .reference(TreasuryService.trimToNull(dto.getReference()))
                .beneficiary(invoice.getSupplierName())
                .label(TreasuryService.truncate(dto.getLabel() != null && !dto.getLabel().isBlank() ? dto.getLabel().trim()
                        : "Paiement facture " + invoice.getInvoiceNumber() + " — " + invoice.getLabel()))
                .dueDate(invoice.getDueDate())
                .credit(amount)
                .category(TreasuryEntryCategory.PAIEMENT_FACTURE)
                .residence(invoice.getResidence()).provider(invoice.getProvider())
                .providerInvoice(invoice).budgetItem(invoice.getBudgetItem())
                .createdBy(syndic)
                .build();
        treasuryService.recordPayment(account, entry, true);
        applyPayment(invoice, amount);
        return toDto(invoice);
    }

    /**
     * Travaux payés par le syndic hors plateforme, confirmés par le prestataire : facture des travaux créée au
     * besoin (montant TTC du devis), paiement enregistré sur le compte choisi à la déclaration. Le paiement a déjà
     * eu lieu : il est enregistré même si le compte passe sous zéro. Idempotent (clé = référence du paiement).
     */
    @Transactional
    public void recordSyndicTravauxPayment(InterventionRequest request, User syndic, User provider, BigDecimal amount,
                                           String paymentReference, Long accountId, LocalDate paidOn, String typeLabel) {
        if (amount == null || amount.signum() <= 0 || treasuryService.sourceAlreadyRecorded(paymentReference)) {
            return;
        }
        ProviderInvoice invoice = invoiceRepository
                .findFirstByInterventionRequestIdAndStatusNot(request.getId(), ProviderInvoiceStatus.ANNULEE)
                .map(found -> invoiceRepository.findByIdForUpdate(found.getId()).orElseThrow())
                .orElseGet(() -> assignReference(ProviderInvoice.builder()
                        .syndic(syndic).residence(request.getResidence()).provider(provider)
                        .supplierName(TreasuryService.truncate(TreasuryService.fullName(provider)))
                        .invoiceNumber(request.getReference() != null ? request.getReference() : "INT-" + request.getId())
                        .invoiceDate(paidOn != null ? paidOn : LocalDate.now())
                        .label(TreasuryService.truncate("Travaux — " + request.getTitle()))
                        .amount(request.getTotalAmount() != null && request.getTotalAmount().signum() > 0
                                ? request.getTotalAmount() : amount)
                        .paidAmount(BigDecimal.ZERO).status(ProviderInvoiceStatus.A_PAYER)
                        .budgetItem(request.getBudgetItem()).interventionRequest(request)
                        .build()));
        TreasuryAccount account = treasuryService.resolvePaymentAccount(syndic, accountId);
        treasuryService.recordPayment(account, TreasuryEntry.builder()
                .entryDate(paidOn != null ? paidOn : LocalDate.now())
                .invoiceNumber(invoice.getInvoiceNumber())
                .reference(paymentReference)
                .beneficiary(invoice.getSupplierName())
                .label(TreasuryService.truncate(typeLabel + " travaux — " + request.getTitle()))
                .credit(amount)
                .category(TreasuryEntryCategory.PAIEMENT_FACTURE)
                .residence(request.getResidence()).provider(provider)
                .providerInvoice(invoice).budgetItem(invoice.getBudgetItem())
                .automatic(true).sourceKey(paymentReference)
                .build(), false);
        // Le montant TTC peut avoir évolué : la facture couvre au moins ce qui a été payé
        BigDecimal paidAfter = invoice.getPaidAmount().add(amount);
        if (paidAfter.compareTo(invoice.getAmount()) > 0) {
            invoice.setAmount(paidAfter);
        }
        applyPayment(invoice, amount);
        log.info("Paiement travaux {} ({} FCFA) enregistré sur la facture {}", paymentReference, amount, invoice.getReference());
    }

    private void applyPayment(ProviderInvoice invoice, BigDecimal amount) {
        invoice.setPaidAmount(invoice.getPaidAmount().add(amount));
        invoice.setStatus(invoice.getRemainingAmount().signum() <= 0
                ? ProviderInvoiceStatus.PAYEE : ProviderInvoiceStatus.PARTIELLEMENT_PAYEE);
        invoiceRepository.save(invoice);
    }

    private ProviderInvoice assignReference(ProviderInvoice invoice) {
        ProviderInvoice saved = invoiceRepository.save(invoice);
        saved.setReference("FAC-" + String.format("%06d", saved.getId()));
        return invoiceRepository.save(saved);
    }

    private ProviderInvoice owned(User syndic, Long id) {
        return invoiceRepository.findByIdAndSyndicId(id, syndic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Facture introuvable"));
    }

    private ProviderInvoiceDTO toDto(ProviderInvoice i) {
        boolean open = i.getStatus() == ProviderInvoiceStatus.A_PAYER || i.getStatus() == ProviderInvoiceStatus.PARTIELLEMENT_PAYEE;
        return ProviderInvoiceDTO.builder()
                .id(i.getId()).reference(i.getReference()).supplierName(i.getSupplierName())
                .providerId(i.getProvider() != null ? i.getProvider().getId() : null)
                .residenceId(i.getResidence() != null ? i.getResidence().getId() : null)
                .residenceName(i.getResidence() != null ? i.getResidence().getName() : null)
                .invoiceNumber(i.getInvoiceNumber()).invoiceDate(i.getInvoiceDate()).dueDate(i.getDueDate())
                .label(i.getLabel()).amount(i.getAmount()).paidAmount(i.getPaidAmount())
                .remainingAmount(i.getRemainingAmount())
                .status(i.getStatus()).statusLabel(i.getStatus() != null ? i.getStatus().getLabel() : null)
                .overdue(open && i.getDueDate() != null && i.getDueDate().isBefore(LocalDate.now()))
                .budgetItemId(i.getBudgetItem() != null ? i.getBudgetItem().getId() : null)
                .budgetItemLabel(i.getBudgetItem() != null ? i.getBudgetItem().getLibelle() : null)
                .interventionId(i.getInterventionRequest() != null ? i.getInterventionRequest().getId() : null)
                .interventionTitle(i.getInterventionRequest() != null ? i.getInterventionRequest().getTitle() : null)
                .documentUrl(i.getDocumentKey() != null ? documentService.urlOf(i.getDocumentKey()) : null)
                .createdAt(i.getCreatedAt())
                .build();
    }
}
