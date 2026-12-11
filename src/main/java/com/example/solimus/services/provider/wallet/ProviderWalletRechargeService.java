package com.example.solimus.services.provider.wallet;

import com.example.solimus.dtos.payment.proof.ProofBatchResultDTO;
import com.example.solimus.dtos.provider.wallet.recharge.AdminDirectRechargeDTO;
import com.example.solimus.dtos.provider.wallet.recharge.AdminRechargePageDTO;
import com.example.solimus.dtos.provider.wallet.recharge.ProviderWalletRechargeDTO;
import com.example.solimus.dtos.provider.wallet.recharge.RechargeInfoDTO;
import com.example.solimus.entities.ProviderWallet;
import com.example.solimus.entities.ProviderWalletRecharge;
import com.example.solimus.entities.ProviderWalletTransaction;
import com.example.solimus.entities.User;
import com.example.solimus.enums.ERole;
import com.example.solimus.enums.OffPlatformPaymentMethod;
import com.example.solimus.enums.ProofStatus;
import com.example.solimus.enums.ProviderWalletTransactionCategory;
import com.example.solimus.enums.RechargeOrigin;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.exceptions.ResourceNotFoundException;
import com.example.solimus.repositories.ProviderWalletRechargeRepository;
import com.example.solimus.repositories.ProviderWalletRepository;
import com.example.solimus.repositories.ProviderWalletTransactionRepository;
import com.example.solimus.repositories.UserRepository;
import com.example.solimus.services.notification.NotificationService;
import com.example.solimus.services.provider.eligibility.ProviderEligibilityService;
import com.example.solimus.services.shared.PaymentProofDocumentService;
import com.example.solimus.utils.AfterCommit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Recharge du wallet prestataire. Trois voies (ouvertes ou fermées par l'admin, réglages du wallet) :
 * <ul>
 *   <li><b>En ligne</b> : le prestataire paie avec Wave ou Orange Money (TouchPay GU, référence RCW-) ;
 *       dès que GU confirme le paiement, le wallet est crédité du montant payé, une seule fois.</li>
 *   <li><b>Par preuve</b> : voir ci-dessous.</li>
 *   <li><b>Crédit direct</b> par l'admin.</li>
 * </ul>
 * Recharge par preuve :
 * <ol>
 *   <li>Le prestataire paie Solimus hors application (instructions : {@code app.provider.recharge.instructions}),
 *       puis envoie sa preuve (montant, moyen, date, description, justificatif PDF/JPG/PNG).</li>
 *   <li>L'admin valide une ou plusieurs preuves : le wallet est crédité (ligne RECHARGE du grand livre) et le
 *       prestataire notifié. Ou il rejette avec un motif : rien n'est crédité.</li>
 *   <li>L'admin peut aussi créditer directement un prestataire (paiement reçu au bureau, geste commercial).</li>
 * </ol>
 * Le solde rechargé ouvre l'accès aux demandes de travaux (solde &gt; seuil) et paie les commissions Solimus
 * sur les travaux réglés hors plateforme. Ce n'est pas un revenu de la plateforme : il n'entre pas dans le
 * wallet Solimus (qui ne contient que les commissions).
 */
@Slf4j
@Service
public class ProviderWalletRechargeService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ProviderWalletRechargeRepository rechargeRepository;
    private final ProviderWalletRepository walletRepository;
    private final ProviderWalletTransactionRepository ledger;
    private final UserRepository userRepository;
    private final PaymentProofDocumentService documentService;
    private final NotificationService notificationService;
    private final ProviderEligibilityService eligibilityService;
    private final WalletBalanceService walletBalanceService;
    // Montants, nombre de preuves en attente, instructions, moyens ouverts : réglés par l'admin
    private final ProviderWalletSettingsService walletSettings;

    public ProviderWalletRechargeService(ProviderWalletRechargeRepository rechargeRepository,
                                         ProviderWalletRepository walletRepository,
                                         ProviderWalletTransactionRepository ledger,
                                         UserRepository userRepository,
                                         PaymentProofDocumentService documentService,
                                         NotificationService notificationService,
                                         ProviderEligibilityService eligibilityService,
                                         WalletBalanceService walletBalanceService,
                                         ProviderWalletSettingsService walletSettings) {
        this.rechargeRepository = rechargeRepository;
        this.walletRepository = walletRepository;
        this.ledger = ledger;
        this.userRepository = userRepository;
        this.documentService = documentService;
        this.notificationService = notificationService;
        this.eligibilityService = eligibilityService;
        this.walletBalanceService = walletBalanceService;
        this.walletSettings = walletSettings;
    }

    // =========================================================================
    // PRESTATAIRE
    // =========================================================================

    @Transactional(readOnly = true)
    public RechargeInfoDTO getInfo() {
        User provider = currentUser();
        var eligibility = eligibilityService.getEligibility(provider);
        var settings = walletSettings.current();
        return RechargeInfoDTO.builder()
                .walletBalance(eligibility.getWalletBalance())
                .minimumBalanceExclusive(eligibility.getMinimumBalanceExclusive())
                .eligible(eligibility.isEligible())
                .missingAmount(eligibility.getMissingAmount())
                .minRechargeAmount(settings.minRechargeAmount())
                .maxRechargeAmount(settings.maxRechargeAmount())
                .instructions(settings.rechargeInstructions())
                .pendingCount(pendingProofs(provider.getId()))
                .maxPendingRecharges(settings.maxPendingRecharges())
                .onlineRechargeEnabled(settings.onlineRechargeEnabled())
                .waveEnabled(settings.onlineRechargeEnabled() && settings.waveEnabled())
                .orangeMoneyEnabled(settings.onlineRechargeEnabled() && settings.orangeMoneyEnabled())
                .proofRechargeEnabled(settings.proofRechargeEnabled())
                .build();
    }

    @Transactional
    public ProviderWalletRechargeDTO submit(BigDecimal amount, OffPlatformPaymentMethod paymentMethod,
                                            LocalDate paymentDate, String description, MultipartFile document) {
        User provider = currentUser();
        var settings = walletSettings.current();
        if (!settings.proofRechargeEnabled()) {
            throw new BadRequestException("La recharge par preuve de paiement est fermée : rechargez avec Wave ou Orange Money");
        }
        int maxPending = settings.maxPendingRecharges();
        checkAmount(amount);
        String cleanDescription = checkDescription(description);
        if (paymentDate != null && paymentDate.isAfter(LocalDate.now())) {
            throw new BadRequestException("La date du paiement ne peut pas être dans le futur");
        }
        if (pendingProofs(provider.getId()) >= maxPending) {
            throw new BadRequestException("Vous avez déjà " + maxPending + " recharge(s) en attente de validation : "
                    + "attendez leur traitement avant d'en envoyer une autre");
        }
        PaymentProofDocumentService.StoredDocument stored = documentService.store(document);

        ProviderWalletRecharge recharge = ProviderWalletRecharge.builder()
                .provider(provider)
                .amount(amount)
                .paymentMethod(paymentMethod != null ? paymentMethod : OffPlatformPaymentMethod.AUTRE)
                .paymentDate(paymentDate != null ? paymentDate : LocalDate.now())
                .description(cleanDescription)
                .documentKey(stored.key())
                .documentName(stored.originalName())
                .documentContentType(stored.contentType())
                .origin(RechargeOrigin.PREUVE_PRESTATAIRE)
                .status(ProofStatus.PENDING_VALIDATION)
                .build();
        recharge = assignReference(recharge);
        log.info("Recharge {} soumise par le prestataire {} : {} FCFA", recharge.getReference(), provider.getId(), amount);
        return toDto(recharge);
    }

    // =========================================================================
    // PRESTATAIRE — RECHARGE EN LIGNE (Wave / Orange Money, TouchPay GU)
    // =========================================================================

    /**
     * Crée la recharge en attente de paiement (référence RCW-…). Le paiement est ensuite lancé chez GU par
     * l'appelant ; le wallet n'est crédité qu'à la confirmation du paiement ({@link #confirmOnlinePayment}).
     */
    @Transactional
    public ProviderWalletRecharge createOnlineRecharge(BigDecimal amount, OffPlatformPaymentMethod method) {
        User provider = currentUser();
        var settings = walletSettings.current();
        if (!settings.onlineRechargeEnabled()) {
            throw new BadRequestException("La recharge en ligne est momentanément fermée par Solimus");
        }
        if (method == OffPlatformPaymentMethod.WAVE && !settings.waveEnabled()) {
            throw new BadRequestException("La recharge par Wave est momentanément fermée : choisissez Orange Money");
        }
        if (method == OffPlatformPaymentMethod.ORANGE_MONEY && !settings.orangeMoneyEnabled()) {
            throw new BadRequestException("La recharge par Orange Money est momentanément fermée : choisissez Wave");
        }
        checkAmount(amount);
        ProviderWalletRecharge recharge = rechargeRepository.save(ProviderWalletRecharge.builder()
                .provider(provider)
                .amount(amount)
                .paymentMethod(method)
                .paymentDate(LocalDate.now())
                .description("Recharge " + method.getLabel() + " depuis l'application")
                .origin(RechargeOrigin.PAIEMENT_EN_LIGNE)
                .status(ProofStatus.PENDING_VALIDATION)
                .build());
        // Référence unique, même si la base est réinitialisée (GU refuse deux fois le même idFromClient)
        recharge.setReference(String.format("RCW-%06d-%s", recharge.getId(),
                Long.toString(System.currentTimeMillis() % 2_176_782_336L, 36).toUpperCase(Locale.ROOT)));
        recharge = rechargeRepository.save(recharge);
        log.info("Recharge en ligne {} créée pour le prestataire {} : {} FCFA ({})",
                recharge.getReference(), provider.getId(), amount, method);
        return recharge;
    }

    /**
     * Confirmation GU d'une recharge en ligne (callback, retour de paiement ou réconciliation) — le statut a
     * déjà été relu chez GU par l'appelant. Succès : wallet crédité du montant payé, une seule fois (même si la
     * tentative avait été marquée échouée entre-temps : l'argent a bien été encaissé). Échec : recharge annulée.
     */
    @Transactional
    public java.util.Map<String, Object> confirmOnlinePayment(String reference, boolean success) {
        ProviderWalletRecharge recharge = rechargeRepository.findByReferenceForUpdate(reference).orElse(null);
        if (recharge == null || recharge.getOrigin() != RechargeOrigin.PAIEMENT_EN_LIGNE) {
            return java.util.Map.of("success", false, "message", "Recharge introuvable : " + reference);
        }
        if (recharge.getWalletTransactionId() != null) {
            return java.util.Map.of("success", true, "message", "Recharge déjà créditée", "reference", reference);
        }
        if (success) {
            credit(recharge, null);
            log.info("Recharge en ligne {} confirmée : {} FCFA crédités au prestataire {}",
                    reference, recharge.getAmount(), recharge.getProvider().getId());
            return java.util.Map.of("success", true, "message", "Wallet crédité", "reference", reference);
        }
        if (recharge.getStatus() == ProofStatus.PENDING_VALIDATION) {
            recharge.setStatus(ProofStatus.REJECTED);
            recharge.setReviewedAt(LocalDateTime.now());
            recharge.setRejectionReason("Paiement non abouti ou annulé chez l'opérateur");
            rechargeRepository.save(recharge);
            log.info("Recharge en ligne {} non aboutie", reference);
        }
        return java.util.Map.of("success", true, "message", "Paiement non abouti : rien n'a été crédité", "reference", reference);
    }

    /** Montant et payeur d'une recharge en ligne encore en attente (lecture pour l'initiation GU). */
    @Transactional(readOnly = true)
    public ProviderWalletRecharge getPendingOnline(String reference) {
        ProviderWalletRecharge recharge = rechargeRepository.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Recharge introuvable pour " + reference));
        if (recharge.getOrigin() != RechargeOrigin.PAIEMENT_EN_LIGNE
                || recharge.getStatus() != ProofStatus.PENDING_VALIDATION || recharge.getWalletTransactionId() != null) {
            throw new BadRequestException("La recharge " + reference + " n'est plus en attente de paiement : relancez une nouvelle recharge");
        }
        recharge.getProvider().getPhone(); // chargé avant la fin de la transaction
        return recharge;
    }

    // Recharges en ligne abandonnées : GU n'est plus interrogé après 24 h, on les clôture (rien n'est crédité)
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 30 * 60_000, initialDelay = 5 * 60_000)
    @Transactional
    public void closeAbandonedOnlineRecharges() {
        var stale = rechargeRepository.findByOriginAndStatusAndSubmittedAtBefore(
                RechargeOrigin.PAIEMENT_EN_LIGNE, ProofStatus.PENDING_VALIDATION, LocalDateTime.now().minusHours(25));
        for (ProviderWalletRecharge r : stale) {
            if (r.getWalletTransactionId() != null) continue;
            r.setStatus(ProofStatus.REJECTED);
            r.setReviewedAt(LocalDateTime.now());
            r.setRejectionReason("Paiement non confirmé par l'opérateur");
            rechargeRepository.save(r);
        }
        if (!stale.isEmpty()) {
            log.info("{} recharge(s) en ligne non confirmée(s) clôturée(s)", stale.size());
        }
    }

    @Transactional(readOnly = true)
    public Page<ProviderWalletRechargeDTO> getMyRecharges(ProofStatus status, int page, int size) {
        User provider = currentUser();
        return rechargeRepository.findForProvider(provider.getId(), status, pageOf(page, size)).map(this::toDto);
    }

    // =========================================================================
    // ADMIN
    // =========================================================================

    @Transactional(readOnly = true)
    public AdminRechargePageDTO listForAdmin(ProofStatus status, String search, int page, int size) {
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return AdminRechargePageDTO.builder()
                .pendingValidationCount(rechargeRepository.countByStatusAndOriginNot(
                        ProofStatus.PENDING_VALIDATION, RechargeOrigin.PAIEMENT_EN_LIGNE))
                .recharges(rechargeRepository.searchForAdmin(status, pattern, pageOf(page, size)).map(this::toDto))
                .build();
    }

    @Transactional(readOnly = true)
    public ProviderWalletRechargeDTO getForAdmin(Long id) {
        return rechargeRepository.findWithProviderById(id).map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Recharge introuvable"));
    }

    @Transactional
    public ProofBatchResultDTO validate(List<Long> ids) {
        User admin = currentUser();
        List<Long> succeeded = new ArrayList<>();
        List<ProofBatchResultDTO.Failure> failures = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(ids)) {
            ProviderWalletRecharge recharge = rechargeRepository.findByIdForUpdate(id).orElse(null);
            String refusal = checkPending(recharge);
            if (refusal != null) {
                failures.add(new ProofBatchResultDTO.Failure(id, refusal));
                continue;
            }
            credit(recharge, admin);
            succeeded.add(id);
        }
        return result(ids.size(), succeeded, failures, "validée(s), wallet(s) crédité(s)");
    }

    @Transactional
    public ProofBatchResultDTO reject(List<Long> ids, String reason) {
        User admin = currentUser();
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty()) {
            throw new BadRequestException("Le motif du rejet est obligatoire");
        }
        List<Long> succeeded = new ArrayList<>();
        List<ProofBatchResultDTO.Failure> failures = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(ids)) {
            ProviderWalletRecharge recharge = rechargeRepository.findByIdForUpdate(id).orElse(null);
            String refusal = checkPending(recharge);
            if (refusal != null) {
                failures.add(new ProofBatchResultDTO.Failure(id, refusal));
                continue;
            }
            recharge.setStatus(ProofStatus.REJECTED);
            recharge.setReviewedAt(LocalDateTime.now());
            recharge.setReviewedBy(admin);
            recharge.setRejectionReason(cleanReason);
            rechargeRepository.save(recharge);
            succeeded.add(id);

            Long providerId = recharge.getProvider().getId();
            String body = "Votre recharge " + recharge.getReference() + " de " + recharge.getAmount().toPlainString()
                    + " FCFA a été refusée : " + cleanReason + ".";
            AfterCommit.run(() -> notificationService.sendPush(providerId, "Recharge refusée", body));
        }
        return result(ids.size(), succeeded, failures, "rejetée(s)");
    }

    /** Crédit immédiat par l'admin (paiement reçu hors application), tracé comme une recharge validée. */
    @Transactional
    public ProviderWalletRechargeDTO creditDirectly(AdminDirectRechargeDTO dto) {
        User admin = currentUser();
        User provider = userRepository.findById(dto.getProviderId())
                .orElseThrow(() -> new ResourceNotFoundException("Prestataire introuvable"));
        if (provider.getRole() == null || provider.getRole().getName() != ERole.ROLE_PRESTATAIRE) {
            throw new BadRequestException("Cet utilisateur n'est pas un prestataire");
        }
        checkAmount(dto.getAmount());
        ProviderWalletRecharge recharge = ProviderWalletRecharge.builder()
                .provider(provider)
                .amount(dto.getAmount())
                .paymentMethod(dto.getPaymentMethod() != null ? dto.getPaymentMethod() : OffPlatformPaymentMethod.AUTRE)
                .paymentDate(LocalDate.now())
                .description(checkDescription(dto.getDescription()))
                .origin(RechargeOrigin.CREDIT_ADMIN)
                .status(ProofStatus.PENDING_VALIDATION)
                .build();
        recharge = assignReference(recharge);
        credit(recharge, admin);
        log.info("Crédit direct {} de {} FCFA sur le wallet du prestataire {} par l'admin {}",
                recharge.getReference(), dto.getAmount(), provider.getId(), admin.getId());
        return toDto(recharge);
    }

    // =========================================================================
    // RÈGLES
    // =========================================================================

    // Crédite le wallet (verrouillé) et marque la recharge validée. Appelé uniquement sur une recharge PENDING
    // verrouillée : walletTransactionId empêche tout double crédit.
    private void credit(ProviderWalletRecharge recharge, User admin) {
        User provider = recharge.getProvider();
        ProviderWallet wallet = walletRepository.findByProviderIdForUpdate(provider.getId())
                .orElseGet(() -> walletRepository.save(ProviderWallet.builder().provider(provider).build()));

        String method = recharge.getPaymentMethod() != null ? recharge.getPaymentMethod().getLabel() : "Autre";
        // admin == null : crédit automatique après confirmation du paiement en ligne
        ProviderWalletTransaction line = new ProviderWalletTransaction();
        line.setWallet(wallet);
        line.setCategory(ProviderWalletTransactionCategory.RECHARGE);
        line.setAmount(recharge.getAmount());
        line.setLabel("Recharge du compte — " + method);
        line.setReference(recharge.getReference());
        line.setTransactionDate(LocalDateTime.now());
        line = ledger.save(line);

        recharge.setStatus(ProofStatus.VALIDATED);
        recharge.setReviewedAt(LocalDateTime.now());
        recharge.setReviewedBy(admin);
        recharge.setWalletTransactionId(line.getId());
        rechargeRepository.save(recharge);

        Long providerId = provider.getId();
        String amount = recharge.getAmount().toPlainString();
        String reference = recharge.getReference();
        AfterCommit.run(() -> {
            BigDecimal balance = walletBalanceService.getCurrentBalance(providerId);
            notificationService.sendPush(providerId, "Compte rechargé",
                    amount + " FCFA crédités sur votre wallet (" + reference + "). Nouveau solde : "
                            + (balance != null ? balance.toPlainString() : "?") + " FCFA.");
        });
    }

    private static String checkPending(ProviderWalletRecharge recharge) {
        if (recharge == null) return "Recharge introuvable";
        if (recharge.getOrigin() == RechargeOrigin.PAIEMENT_EN_LIGNE) {
            return "Recharge payée par Wave / Orange Money : elle est créditée automatiquement à la confirmation du paiement";
        }
        if (recharge.getStatus() != ProofStatus.PENDING_VALIDATION || recharge.getWalletTransactionId() != null) {
            return "Recharge déjà traitée (" + recharge.getStatus().getLabel() + ")";
        }
        return null;
    }

    private void checkAmount(BigDecimal amount) {
        var settings = walletSettings.current();
        BigDecimal minAmount = settings.minRechargeAmount();
        BigDecimal maxAmount = settings.maxRechargeAmount();
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("Le montant de la recharge doit être positif");
        }
        if (amount.stripTrailingZeros().scale() > 0) {
            throw new BadRequestException("Le montant doit être un nombre entier de FCFA");
        }
        if (amount.compareTo(minAmount) < 0) {
            throw new BadRequestException("Recharge minimum : " + minAmount.toPlainString() + " FCFA");
        }
        if (amount.compareTo(maxAmount) > 0) {
            throw new BadRequestException("Recharge maximum : " + maxAmount.toPlainString() + " FCFA");
        }
    }

    private static String checkDescription(String description) {
        String clean = description == null ? "" : description.trim();
        if (clean.length() < 3 || clean.length() > 1000) {
            throw new BadRequestException("La description doit contenir entre 3 et 1000 caractères");
        }
        return clean;
    }

    private ProviderWalletRecharge assignReference(ProviderWalletRecharge recharge) {
        ProviderWalletRecharge saved = rechargeRepository.save(recharge);
        saved.setReference("RCH-" + String.format("%06d", saved.getId()));
        return rechargeRepository.save(saved);
    }

    private long pendingProofs(Long providerId) {
        return rechargeRepository.countByProviderIdAndStatusAndOriginNot(
                providerId, ProofStatus.PENDING_VALIDATION, RechargeOrigin.PAIEMENT_EN_LIGNE);
    }

    private static ProofBatchResultDTO result(int requested, List<Long> succeeded,
                                              List<ProofBatchResultDTO.Failure> failures, String verb) {
        return ProofBatchResultDTO.builder()
                .requested(requested)
                .succeeded(succeeded.size())
                .failed(failures.size())
                .succeededIds(succeeded)
                .failures(failures)
                .message(succeeded.size() + " recharge(s) " + verb
                        + (failures.isEmpty() ? "" : ", " + failures.size() + " non traitée(s)"))
                .build();
    }

    private static PageRequest pageOf(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
    }

    private ProviderWalletRechargeDTO toDto(ProviderWalletRecharge r) {
        User p = r.getProvider();
        return ProviderWalletRechargeDTO.builder()
                .id(r.getId())
                .reference(r.getReference())
                .providerId(p != null ? p.getId() : null)
                .providerName(p != null ? (p.getFirstName() + " " + p.getLastName()).trim() : null)
                .providerEmail(p != null ? p.getEmail() : null)
                .providerPhone(p != null ? p.getPhone() : null)
                .amount(r.getAmount())
                .paymentMethod(r.getPaymentMethod())
                .paymentMethodLabel(r.getPaymentMethod() != null ? r.getPaymentMethod().getLabel() : null)
                .paymentDate(r.getPaymentDate())
                .description(r.getDescription())
                .documentUrl(r.getDocumentKey() != null ? documentService.urlOf(r.getDocumentKey()) : null)
                .documentName(r.getDocumentName())
                .documentContentType(r.getDocumentContentType())
                .origin(r.getOrigin())
                .originLabel(r.getOrigin() != null ? r.getOrigin().getLabel() : null)
                .status(r.getStatus())
                .statusLabel(statusLabel(r))
                .submittedAt(r.getSubmittedAt())
                .reviewedAt(r.getReviewedAt())
                .reviewedByName(r.getReviewedBy() != null
                        ? (r.getReviewedBy().getFirstName() + " " + r.getReviewedBy().getLastName()).trim() : null)
                .rejectionReason(r.getRejectionReason())
                .build();
    }

    private static String statusLabel(ProviderWalletRecharge r) {
        if (r.getStatus() == null) return null;
        if (r.getOrigin() == RechargeOrigin.PAIEMENT_EN_LIGNE) {
            return switch (r.getStatus()) {
                case PENDING_VALIDATION -> "Paiement en cours";
                case VALIDATED -> "Payée, wallet crédité";
                case REJECTED -> "Paiement non abouti";
            };
        }
        return r.getStatus().getLabel();
    }

    private User currentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
    }
}
