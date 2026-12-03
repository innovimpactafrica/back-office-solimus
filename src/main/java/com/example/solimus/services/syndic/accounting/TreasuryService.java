package com.example.solimus.services.syndic.accounting;

import com.example.solimus.dtos.syndic.accounting.BalancesByCategoryDTO;
import com.example.solimus.dtos.syndic.accounting.ExpenseResultDTO;
import com.example.solimus.dtos.syndic.accounting.InternalTransferRequestDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryCategoryDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryCategoryRequestDTO;
import com.example.solimus.entities.Budget;
import com.example.solimus.entities.TreasuryCategory;
import com.example.solimus.enums.BudgetStatus;
import com.example.solimus.repositories.SyndicWalletTransactionRepository;
import com.example.solimus.repositories.TreasuryCategoryRepository;
import com.example.solimus.dtos.syndic.accounting.InternalTransferResultDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountRequestDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountsOverviewDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryEntryDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryEntryPageDTO;
import com.example.solimus.entities.BudgetItem;
import com.example.solimus.entities.Residence;
import com.example.solimus.entities.TreasuryAccount;
import com.example.solimus.entities.TreasuryEntry;
import com.example.solimus.entities.User;
import com.example.solimus.enums.ChargePaymentMethod;
import com.example.solimus.enums.OffPlatformPaymentMethod;
import com.example.solimus.enums.TreasuryAccountType;
import com.example.solimus.enums.TreasuryEntryCategory;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.exceptions.ResourceNotFoundException;
import com.example.solimus.repositories.BudgetItemRepository;
import com.example.solimus.repositories.ResidenceRepository;
import com.example.solimus.repositories.TreasuryAccountRepository;
import com.example.solimus.repositories.TreasuryEntryRepository;
import com.example.solimus.repositories.UserRepository;
import com.example.solimus.services.shared.PaymentProofDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Comptes de trésorerie (« wallets ») du syndic et leur journal.
 * <ul>
 *   <li>Comptes : Banque, Caisse, Orange Money, Wave… créés dans les paramètres. Solde = solde d'ouverture
 *       + Σ débits (encaissements) − Σ crédits (décaissements), jamais stocké.</li>
 *   <li>Opérations manuelles : approvisionnement (recharge du compte), autre encaissement, dépense.</li>
 *   <li>Virement interne : une sortie sur le compte source et une entrée sur le compte cible, même référence.</li>
 *   <li>Écritures automatiques : encaissement d'un paiement de charge validé, paiement d'une facture prestataire.</li>
 *   <li>Traçabilité : aucune écriture n'est modifiée ni supprimée ; une erreur se corrige par une extourne.</li>
 * </ul>
 * Un compte ne peut pas passer sous zéro, sauf un compte BANQUE (découvert autorisé).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TreasuryService {

    private static final int MAX_PAGE_SIZE = 200;
    // Opérations saisies au formulaire « Enregistrer une opération » : encaissements uniquement. Les dépenses
    // passent par recordExpense (poste budgétaire obligatoire), les factures par le module Factures.
    private static final Set<TreasuryEntryCategory> OPERATION_CATEGORIES =
            EnumSet.of(TreasuryEntryCategory.APPROVISIONNEMENT, TreasuryEntryCategory.AUTRE_ENCAISSEMENT);
    // Écritures manuelles extournables (corrigées par une écriture inverse)
    private static final Set<TreasuryEntryCategory> REVERSIBLE_CATEGORIES =
            EnumSet.of(TreasuryEntryCategory.APPROVISIONNEMENT, TreasuryEntryCategory.AUTRE_ENCAISSEMENT,
                    TreasuryEntryCategory.DEPENSE);
    public static final List<TreasuryEntryCategory> EXPENSE_CATEGORIES =
            List.of(TreasuryEntryCategory.DEPENSE, TreasuryEntryCategory.PAIEMENT_FACTURE);

    private final TreasuryAccountRepository accountRepository;
    private final TreasuryEntryRepository entryRepository;
    private final ResidenceRepository residenceRepository;
    private final BudgetItemRepository budgetItemRepository;
    private final UserRepository userRepository;
    private final PaymentProofDocumentService documentService;
    private final TreasuryCategoryRepository categoryRepository;
    private final SyndicWalletTransactionRepository syndicWalletTransactionRepository;

    // =========================================================================
    // COMPTES (paramètres)
    // =========================================================================

    @Transactional(readOnly = true)
    public TreasuryAccountsOverviewDTO listAccounts() {
        User syndic = currentUser();
        List<TreasuryAccountDTO> accounts = accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId())
                .stream().map(this::toDto).toList();
        BigDecimal total = accounts.stream().filter(TreasuryAccountDTO::isActive)
                .map(TreasuryAccountDTO::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        return TreasuryAccountsOverviewDTO.builder().totalBalance(total).accountCount(accounts.size()).accounts(accounts).build();
    }

    @Transactional(readOnly = true)
    public TreasuryAccountDTO getAccount(Long id) {
        return toDto(ownedAccount(currentUser(), id));
    }

    @Transactional
    public TreasuryAccountDTO createAccount(TreasuryAccountRequestDTO dto) {
        User syndic = currentUser();
        String name = cleanName(dto.getName());
        TreasuryCategory category = resolveCategory(syndic, dto.getCategoryId(), dto.getType());
        if (accountRepository.existsBySyndicIdAndNameIgnoreCase(syndic.getId(), name)) {
            throw new BadRequestException("Un compte nommé « " + name + " » existe déjà");
        }
        boolean first = accountRepository.countBySyndicId(syndic.getId()) == 0;
        TreasuryAccount account = TreasuryAccount.builder()
                .syndic(syndic)
                .residence(dto.getResidenceId() != null ? ownedResidence(syndic, dto.getResidenceId()) : null)
                .name(name)
                .category(category)
                .type(category.getNature())
                .accountNumber(trimToNull(dto.getAccountNumber()))
                .openingBalance(dto.getOpeningBalance() != null ? dto.getOpeningBalance() : BigDecimal.ZERO)
                .openingDate(dto.getOpeningDate() != null ? dto.getOpeningDate() : LocalDate.now())
                // Le premier compte sert par défaut aux écritures automatiques
                .defaultForCollections(first || Boolean.TRUE.equals(dto.getDefaultForCollections()))
                .defaultForPayments(first || Boolean.TRUE.equals(dto.getDefaultForPayments()))
                .active(true)
                .build();
        account = accountRepository.save(account);
        applyDefaults(account);
        log.info("Compte de trésorerie {} « {} » créé par le syndic {}", account.getId(), name, syndic.getId());
        return toDto(account);
    }

    @Transactional
    public TreasuryAccountDTO updateAccount(Long id, TreasuryAccountRequestDTO dto) {
        User syndic = currentUser();
        TreasuryAccount account = ownedAccount(syndic, id);
        if (dto.getName() != null) {
            String name = cleanName(dto.getName());
            if (accountRepository.existsBySyndicIdAndNameIgnoreCaseAndIdNot(syndic.getId(), name, id)) {
                throw new BadRequestException("Un compte nommé « " + name + " » existe déjà");
            }
            account.setName(name);
        }
        if (dto.getCategoryId() != null || dto.getType() != null) {
            TreasuryCategory category = resolveCategory(syndic, dto.getCategoryId(), dto.getType());
            account.setCategory(category);
            account.setType(category.getNature());
        }
        if (dto.getAccountNumber() != null) account.setAccountNumber(trimToNull(dto.getAccountNumber()));
        if (dto.getResidenceId() != null) account.setResidence(ownedResidence(syndic, dto.getResidenceId()));
        if (dto.getOpeningBalance() != null || dto.getOpeningDate() != null) {
            if (entryRepository.existsByAccountId(id)) {
                throw new BadRequestException("Le solde d'ouverture ne peut plus changer : des écritures sont déjà passées "
                        + "sur ce compte. Corrigez par une opération.");
            }
            if (dto.getOpeningBalance() != null) account.setOpeningBalance(dto.getOpeningBalance());
            if (dto.getOpeningDate() != null) account.setOpeningDate(dto.getOpeningDate());
        }
        if (dto.getDefaultForCollections() != null) account.setDefaultForCollections(dto.getDefaultForCollections());
        if (dto.getDefaultForPayments() != null) account.setDefaultForPayments(dto.getDefaultForPayments());
        if (dto.getActive() != null) account.setActive(dto.getActive());
        account = accountRepository.save(account);
        applyDefaults(account);
        return toDto(account);
    }

    /** Suppression d'un compte sans aucune écriture ; sinon, le désactiver (traçabilité). */
    @Transactional
    public void deleteAccount(Long id) {
        TreasuryAccount account = ownedAccount(currentUser(), id);
        if (entryRepository.existsByAccountId(id)) {
            throw new BadRequestException("Ce compte a des écritures : il ne peut pas être supprimé. "
                    + "Désactivez-le (active=false) pour le clôturer.");
        }
        accountRepository.delete(account);
    }

    // =========================================================================
    // JOURNAL ET OPÉRATIONS
    // =========================================================================

    @Transactional(readOnly = true)
    public TreasuryEntryPageDTO listEntries(Long accountId, LocalDate from, LocalDate to,
                                           TreasuryEntryCategory category, String search, int page, int size) {
        TreasuryAccount account = ownedAccount(currentUser(), accountId);
        LocalDate start = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate end = to != null ? to : LocalDate.of(2999, 12, 31);
        if (start.isAfter(end)) {
            throw new BadRequestException("La date de début doit précéder la date de fin");
        }
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        Page<TreasuryEntryDTO> entries = entryRepository
                .search(accountId, start, end, category, pattern,
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE)))
                .map(this::toDto);
        BigDecimal[] period = sums(entryRepository.sumDebitCreditBetween(accountId, start, end));
        return TreasuryEntryPageDTO.builder()
                .accountId(account.getId())
                .accountName(account.getName())
                .balance(balanceOf(account))
                .from(from).to(to)
                .periodDebit(period[0]).periodCredit(period[1])
                .entries(entries)
                .build();
    }

    /**
     * Opération manuelle (bouton « Enregistrer une opération ») : APPROVISIONNEMENT (recharge du compte),
     * AUTRE_ENCAISSEMENT ou DEPENSE. Les encaissements de charges et les paiements de factures passent par
     * leurs propres écrans, pour que les balances restent justes.
     */
    @Transactional
    public TreasuryEntryDTO recordOperation(Long accountId, TreasuryEntryCategory category, BigDecimal amount,
                                            LocalDate entryDate, String label, String pieceNumber, String invoiceNumber,
                                            String reference, String beneficiary, LocalDate dueDate, Long residenceId,
                                            Long budgetItemId, MultipartFile document) {
        User syndic = currentUser();
        if (category == TreasuryEntryCategory.DEPENSE) {
            throw new BadRequestException("Une dépense s'enregistre avec son poste budgétaire : "
                    + "POST /api/syndic/treasury/expenses (compte + poste budgétaire obligatoires).");
        }
        if (category == null || !OPERATION_CATEGORIES.contains(category)) {
            throw new BadRequestException("Type d'opération : APPROVISIONNEMENT (recharge du compte) ou AUTRE_ENCAISSEMENT. "
                    + "Les paiements de charges se valident depuis les preuves de paiement, les factures depuis le module Factures.");
        }
        checkAmount(amount);
        TreasuryAccount account = lockOwnedActiveAccount(syndic, accountId);
        Residence residence = residenceId != null ? ownedResidence(syndic, residenceId) : account.getResidence();
        BudgetItem budgetItem = null;
        if (budgetItemId != null) {
            if (category.isInflow()) {
                throw new BadRequestException("Un poste budgétaire ne s'impute que sur une dépense");
            }
            budgetItem = ownedBudgetItem(syndic, budgetItemId);
            residence = budgetItem.getBudget().getResidence();
        }
        if (!category.isInflow()) {
            assertCanSpend(account, amount);
        }
        String documentKey = null;
        if (document != null && !document.isEmpty()) {
            documentKey = documentService.store(document).key();
        }
        TreasuryEntry entry = TreasuryEntry.builder()
                .account(account)
                .entryDate(entryDate != null ? entryDate : LocalDate.now())
                .pieceNumber(trimToNull(pieceNumber))
                .invoiceNumber(trimToNull(invoiceNumber))
                .reference(trimToNull(reference))
                .beneficiary(trimToNull(beneficiary))
                .label(requiredLabel(label))
                .dueDate(dueDate)
                .debit(category.isInflow() ? amount : BigDecimal.ZERO)
                .credit(category.isInflow() ? BigDecimal.ZERO : amount)
                .category(category)
                .residence(residence)
                .budgetItem(budgetItem)
                .documentKey(documentKey)
                .createdBy(syndic)
                .build();
        return toDto(saveWithPieceNumber(entry));
    }

    @Transactional
    public InternalTransferResultDTO transfer(InternalTransferRequestDTO dto) {
        User syndic = currentUser();
        if (dto.getFromAccountId().equals(dto.getToAccountId())) {
            throw new BadRequestException("Choisissez deux comptes différents");
        }
        checkAmount(dto.getAmount());
        // Verrous dans un ordre fixe (id croissant) : deux virements croisés ne s'interbloquent pas
        Long first = Math.min(dto.getFromAccountId(), dto.getToAccountId());
        Long second = Math.max(dto.getFromAccountId(), dto.getToAccountId());
        TreasuryAccount a = lockOwnedActiveAccount(syndic, first);
        TreasuryAccount b = lockOwnedActiveAccount(syndic, second);
        TreasuryAccount from = a.getId().equals(dto.getFromAccountId()) ? a : b;
        TreasuryAccount to = from == a ? b : a;
        assertCanSpend(from, dto.getAmount());

        String transferRef = "VIR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        LocalDate date = dto.getEntryDate() != null ? dto.getEntryDate() : LocalDate.now();
        String label = dto.getLabel() != null && !dto.getLabel().isBlank() ? dto.getLabel().trim()
                : "Virement interne " + from.getName() + " → " + to.getName();
        TreasuryEntry out = saveWithPieceNumber(TreasuryEntry.builder()
                .account(from).entryDate(date).pieceNumber(trimToNull(dto.getPieceNumber()))
                .reference(trimToNull(dto.getReference())).beneficiary(to.getName())
                .label(truncate(label)).credit(dto.getAmount())
                .category(TreasuryEntryCategory.VIREMENT_INTERNE_SORTIE)
                .residence(from.getResidence()).transferRef(transferRef).createdBy(syndic).build());
        TreasuryEntry in = TreasuryEntry.builder()
                .account(to).entryDate(date).pieceNumber(out.getPieceNumber())
                .reference(trimToNull(dto.getReference())).beneficiary(to.getName())
                .label(truncate(label)).debit(dto.getAmount())
                .category(TreasuryEntryCategory.VIREMENT_INTERNE_ENTREE)
                .residence(to.getResidence()).transferRef(transferRef).createdBy(syndic).build();
        in = entryRepository.save(in);
        log.info("Virement interne {} : {} FCFA du compte {} vers le compte {}", transferRef, dto.getAmount(),
                from.getId(), to.getId());
        return InternalTransferResultDTO.builder().transferRef(transferRef).amount(dto.getAmount())
                .outgoing(toDto(out)).incoming(toDto(in)).build();
    }

    /**
     * Extourne (annulation tracée) d'une opération manuelle ou d'un virement interne : écriture(s) inverse(s),
     * l'original reste visible. Les écritures automatiques se corrigent depuis leur module d'origine.
     */
    @Transactional
    public List<TreasuryEntryDTO> reverse(Long entryId, String reason) {
        User syndic = currentUser();
        TreasuryEntry original = entryRepository.findById(entryId)
                .filter(e -> e.getAccount().getSyndic().getId().equals(syndic.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Écriture introuvable"));
        if (!isReversible(original)) {
            throw new BadRequestException("Seules les opérations manuelles et les virements internes s'extournent ici");
        }
        String sourceKey = "EXT-" + original.getId();
        if (entryRepository.existsBySourceKey(sourceKey)) {
            throw new BadRequestException("Cette écriture a déjà été extournée");
        }
        List<TreasuryEntry> toReverse = original.getTransferRef() != null
                ? entryRepository.findByTransferRef(original.getTransferRef()) : List.of(original);
        List<TreasuryEntryDTO> created = new ArrayList<>();
        for (TreasuryEntry e : toReverse) {
            TreasuryAccount account = accountRepository.findByIdForUpdate(e.getAccount().getId()).orElseThrow();
            // Annuler un encaissement retire de l'argent du compte : le solde doit le permettre
            if (e.getDebit().signum() > 0) {
                assertCanSpend(account, e.getDebit());
            }
            String key = "EXT-" + e.getId();
            if (entryRepository.existsBySourceKey(key)) continue;
            TreasuryEntry reversal = TreasuryEntry.builder()
                    .account(account).entryDate(LocalDate.now()).pieceNumber(null)
                    .invoiceNumber(e.getInvoiceNumber()).reference(e.getPieceNumber())
                    .beneficiary(e.getBeneficiary())
                    .label(truncate("Extourne " + (e.getPieceNumber() != null ? e.getPieceNumber() + " " : "")
                            + "— " + e.getLabel() + (reason != null && !reason.isBlank() ? " (" + reason.trim() + ")" : "")))
                    .debit(e.getCredit()).credit(e.getDebit())
                    .category(e.getCategory()).residence(e.getResidence()).budgetItem(e.getBudgetItem())
                    .transferRef(e.getTransferRef()).sourceKey(key).createdBy(syndic).build();
            created.add(toDto(saveWithPieceNumber(reversal)));
        }
        return created;
    }

    // =========================================================================
    // ÉCRITURES AUTOMATIQUES (appelées par les autres modules, dans leur transaction)
    // =========================================================================

    /**
     * Encaissement d'un paiement de charge validé (preuve validée par le syndic, ou paiement en ligne confirmé).
     * Compte : celui choisi, sinon celui du moyen de paiement (Wave, Orange Money), sinon le compte des
     * encaissements par défaut ; un compte « Caisse » est créé si le syndic n'en a aucun. Idempotent (clé).
     */
    @Transactional
    public void recordChargeCollection(User syndic, Residence residence, User coOwner, BigDecimal amount,
                                       String paymentReference, String label, Long accountId, TreasuryAccountType methodType) {
        if (amount == null || amount.signum() <= 0 || paymentReference == null
                || entryRepository.existsBySourceKey(paymentReference)) {
            return;
        }
        TreasuryAccount account = resolveAccount(syndic, accountId, methodType, true);
        saveWithPieceNumber(TreasuryEntry.builder()
                .account(account).entryDate(LocalDate.now())
                .reference(paymentReference)
                .beneficiary(coOwner != null ? fullName(coOwner) : null)
                .label(truncate(label))
                .debit(amount)
                .category(TreasuryEntryCategory.ENCAISSEMENT_CHARGES)
                .residence(residence).coOwner(coOwner)
                .automatic(true).sourceKey(paymentReference)
                .build());
        log.info("Encaissement {} FCFA ({}) enregistré sur le compte {}", amount, paymentReference, account.getId());
    }

    /** Compte à utiliser pour un paiement sortant : celui choisi, sinon celui par défaut (créé au besoin). */
    @Transactional
    public TreasuryAccount resolvePaymentAccount(User syndic, Long accountId) {
        TreasuryAccount account = resolveAccount(syndic, accountId, null, false);
        return accountRepository.findByIdForUpdate(account.getId()).orElseThrow();
    }

    /** Décaissement (paiement d'une facture prestataire), sur un compte déjà verrouillé. */
    @Transactional
    public TreasuryEntry recordPayment(TreasuryAccount lockedAccount, TreasuryEntry entry, boolean checkBalance) {
        if (checkBalance) {
            assertCanSpend(lockedAccount, entry.getCredit());
        }
        entry.setAccount(lockedAccount);
        return saveWithPieceNumber(entry);
    }

    /** Contrôle qu'un compte appartient au syndic et est actif (choix d'un compte avant une écriture différée). */
    @Transactional(readOnly = true)
    public void assertOwnedActiveAccount(User syndic, Long accountId) {
        TreasuryAccount account = ownedAccount(syndic, accountId);
        if (!account.isActive()) {
            throw new BadRequestException("Le compte « " + account.getName() + " » est clôturé");
        }
    }

    public boolean sourceAlreadyRecorded(String sourceKey) {
        return sourceKey != null && entryRepository.existsBySourceKey(sourceKey);
    }

    public static TreasuryAccountType typeOf(ChargePaymentMethod method) {
        if (method == null) return null;
        return switch (method) {
            case WAVE -> TreasuryAccountType.WAVE;
            case ORANGE_MONEY -> TreasuryAccountType.ORANGE_MONEY;
            case CARTE_BANCAIRE -> TreasuryAccountType.BANQUE;
        };
    }

    public static TreasuryAccountType typeOf(OffPlatformPaymentMethod method) {
        if (method == null) return null;
        return switch (method) {
            case WAVE -> TreasuryAccountType.WAVE;
            case ORANGE_MONEY -> TreasuryAccountType.ORANGE_MONEY;
            case ESPECES -> TreasuryAccountType.CAISSE;
            case VIREMENT, CHEQUE -> TreasuryAccountType.BANQUE;
            case AUTRE -> null;
        };
    }

    // =========================================================================
    // SOLDES
    // =========================================================================

    public BigDecimal balanceOf(TreasuryAccount account) {
        BigDecimal[] s = sums(entryRepository.sumDebitCredit(account.getId()));
        BigDecimal opening = account.getOpeningBalance() == null ? BigDecimal.ZERO : account.getOpeningBalance();
        return opening.add(s[0]).subtract(s[1]);
    }

    /** Comptes actifs du syndic, avec solde (filtrés sur une résidence : ses comptes dédiés uniquement). */
    @Transactional(readOnly = true)
    public List<TreasuryAccountDTO> activeAccounts(User syndic, Long residenceId) {
        return accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId()).stream()
                .filter(TreasuryAccount::isActive)
                .filter(a -> residenceId == null || (a.getResidence() != null && a.getResidence().getId().equals(residenceId)))
                .map(this::toDto).toList();
    }

    // =========================================================================
    // CATÉGORIES DE COMPTES (paramétrables)
    // =========================================================================

    @Transactional
    public List<TreasuryCategoryDTO> listCategories() {
        User syndic = currentUser();
        ensureDefaultCategories(syndic);
        List<TreasuryAccount> accounts = accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId());
        return categoryRepository.findBySyndicIdOrderBySystemDescNameAsc(syndic.getId()).stream()
                .map(c -> toDto(c, accounts)).toList();
    }

    @Transactional
    public TreasuryCategoryDTO createCategory(TreasuryCategoryRequestDTO dto) {
        User syndic = currentUser();
        ensureDefaultCategories(syndic);
        String name = cleanCategoryName(dto.getName());
        if (categoryRepository.existsBySyndicIdAndNameIgnoreCase(syndic.getId(), name)) {
            throw new BadRequestException("La catégorie « " + name + " » existe déjà");
        }
        TreasuryCategory category = categoryRepository.save(TreasuryCategory.builder()
                .syndic(syndic).name(name)
                .nature(dto.getNature() != null ? dto.getNature() : TreasuryAccountType.AUTRE)
                .system(false).active(dto.getActive() == null || dto.getActive()).build());
        return toDto(category, List.of());
    }

    @Transactional
    public TreasuryCategoryDTO updateCategory(Long id, TreasuryCategoryRequestDTO dto) {
        User syndic = currentUser();
        TreasuryCategory category = categoryRepository.findByIdAndSyndicId(id, syndic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Catégorie introuvable"));
        if (dto.getName() != null) {
            String name = cleanCategoryName(dto.getName());
            if (categoryRepository.existsBySyndicIdAndNameIgnoreCaseAndIdNot(syndic.getId(), name, id)) {
                throw new BadRequestException("La catégorie « " + name + " » existe déjà");
            }
            category.setName(name);
        }
        if (dto.getNature() != null && dto.getNature() != category.getNature()) {
            if (category.isSystem()) {
                throw new BadRequestException("La nature d'une catégorie par défaut ne change pas (renommez-la seulement)");
            }
            category.setNature(dto.getNature());
            // Les comptes de cette catégorie suivent la nouvelle nature
            accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId()).stream()
                    .filter(a -> a.getCategory() != null && a.getCategory().getId().equals(id))
                    .forEach(a -> { a.setType(dto.getNature()); accountRepository.save(a); });
        }
        if (dto.getActive() != null) {
            if (!dto.getActive() && category.isSystem()) {
                throw new BadRequestException("Une catégorie par défaut ne peut pas être désactivée");
            }
            category.setActive(dto.getActive());
        }
        category = categoryRepository.save(category);
        return toDto(category, accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId()));
    }

    @Transactional
    public void deleteCategory(Long id) {
        User syndic = currentUser();
        TreasuryCategory category = categoryRepository.findByIdAndSyndicId(id, syndic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Catégorie introuvable"));
        if (category.isSystem()) {
            throw new BadRequestException("Une catégorie par défaut ne peut pas être supprimée");
        }
        if (accountRepository.existsByCategoryId(id)) {
            throw new BadRequestException("Des comptes utilisent cette catégorie : changez-les de catégorie ou désactivez-la");
        }
        categoryRepository.delete(category);
    }

    /** État des wallets : solde total (= trésorerie) et solde par catégorie (comptes actifs). */
    @Transactional
    public BalancesByCategoryDTO balancesByCategory(Long residenceId) {
        User syndic = currentUser();
        if (residenceId != null) ownedResidence(syndic, residenceId);
        return balancesByCategory(syndic, residenceId);
    }

    @Transactional
    public BalancesByCategoryDTO balancesByCategory(User syndic, Long residenceId) {
        ensureDefaultCategories(syndic);
        List<TreasuryAccount> accounts = accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId()).stream()
                .filter(a -> residenceId == null || (a.getResidence() != null && a.getResidence().getId().equals(residenceId)))
                .toList();
        List<TreasuryCategoryDTO> categories = categoryRepository.findBySyndicIdOrderBySystemDescNameAsc(syndic.getId())
                .stream().map(c -> toDto(c, accounts)).toList();
        BigDecimal total = categories.stream().map(TreasuryCategoryDTO::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        return BalancesByCategoryDTO.builder().totalBalance(total).categories(categories).build();
    }

    // =========================================================================
    // DÉPENSE (compte + poste budgétaire obligatoires)
    // =========================================================================

    /**
     * Dépense : sortie d'argent du compte choisi, imputée au poste budgétaire choisi. Elle diminue le solde du
     * compte, compte dans le réalisé du budget et apparaît dans les transactions du compte.
     * Règles : budget ACTIF (ni brouillon, ni clôturé) ; un compte dédié à une résidence ne paie que les dépenses
     * de cette résidence ; solde suffisant (sauf BANQUE). Un dépassement du poste est accepté mais signalé.
     */
    @Transactional
    public ExpenseResultDTO recordExpense(Long accountId, Long budgetItemId, BigDecimal amount, LocalDate entryDate,
                                          String label, String pieceNumber, String invoiceNumber, String reference,
                                          String beneficiary, LocalDate dueDate, MultipartFile document) {
        User syndic = currentUser();
        if (accountId == null) throw new BadRequestException("Le compte de trésorerie est obligatoire");
        if (budgetItemId == null) throw new BadRequestException("Le poste budgétaire est obligatoire");
        checkAmount(amount);
        BudgetItem budgetItem = ownedBudgetItem(syndic, budgetItemId);
        Budget budget = budgetItem.getBudget();
        if (budget.getStatus() != BudgetStatus.ACTIVE) {
            throw new BadRequestException("Le budget " + (budget.getReference() != null ? budget.getReference() + " " : "")
                    + "n'est pas actif (" + budget.getStatus() + ") : aucune dépense ne peut y être imputée");
        }
        TreasuryAccount account = lockOwnedActiveAccount(syndic, accountId);
        Residence residence = budget.getResidence();
        if (account.getResidence() != null && !account.getResidence().getId().equals(residence.getId())) {
            throw new BadRequestException("Le compte « " + account.getName() + " » est réservé à la résidence "
                    + account.getResidence().getName() + " : il ne peut pas payer une dépense de " + residence.getName());
        }
        assertCanSpend(account, amount);
        String documentKey = null;
        if (document != null && !document.isEmpty()) {
            documentKey = documentService.store(document).key();
        }
        TreasuryEntry entry = saveWithPieceNumber(TreasuryEntry.builder()
                .account(account)
                .entryDate(entryDate != null ? entryDate : LocalDate.now())
                .pieceNumber(trimToNull(pieceNumber))
                .invoiceNumber(trimToNull(invoiceNumber))
                .reference(trimToNull(reference))
                .beneficiary(trimToNull(beneficiary))
                .label(requiredLabel(label))
                .dueDate(dueDate)
                .credit(amount)
                .category(TreasuryEntryCategory.DEPENSE)
                .residence(residence)
                .budgetItem(budgetItem)
                .documentKey(documentKey)
                .createdBy(syndic)
                .build());
        BigDecimal realized = realizedOf(budgetItem);
        BigDecimal planned = budgetItem.getMontant() == null ? BigDecimal.ZERO : budgetItem.getMontant();
        BigDecimal remaining = planned.subtract(realized);
        boolean over = remaining.signum() < 0;
        return ExpenseResultDTO.builder()
                .entry(toDto(entry))
                .accountBalance(balanceOf(account))
                .budgetId(budget.getId()).budgetReference(budget.getReference())
                .budgetItemId(budgetItem.getId()).budgetItemLabel(budgetItem.getLibelle())
                .plannedAmount(planned).realizedAmount(realized).remainingAmount(remaining)
                .overBudget(over)
                .warning(over ? "Poste « " + budgetItem.getLibelle() + " » dépassé de " + remaining.negate().toPlainString() + " FCFA" : null)
                .build();
    }

    /** Réalisé d'un poste : anciennes dépenses du wallet + dépenses et factures payées depuis les comptes. */
    public BigDecimal realizedOf(BudgetItem item) {
        BigDecimal legacy = syndicWalletTransactionRepository.sumByBudgetItemId(item.getId());
        BigDecimal treasury = entryRepository.sumNetOutflowByBudgetItemId(item.getId(), EXPENSE_CATEGORIES);
        return (legacy == null ? BigDecimal.ZERO : legacy).add(treasury == null ? BigDecimal.ZERO : treasury);
    }

    // =========================================================================
    // RÉCAPITULATIF ENTRÉES / SORTIES
    // =========================================================================

    /** Entrées / sorties sur une période (défaut : mois en cours), tous comptes ou filtrés. */
    @Transactional(readOnly = true)
    public com.example.solimus.dtos.syndic.accounting.TreasurySummaryDTO summary(Long accountId, Long categoryId,
                                                                               Long residenceId, LocalDate from, LocalDate to) {
        User syndic = currentUser();
        if (residenceId != null) ownedResidence(syndic, residenceId);
        if (accountId != null) ownedAccount(syndic, accountId);
        LocalDate start = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate end = to != null ? to : LocalDate.now();
        if (start.isAfter(end)) throw new BadRequestException("La date de début doit précéder la date de fin");
        List<Object[]> rows = entryRepository.summarize(syndic.getId(), accountId, categoryId, residenceId, start, end);
        Object[] r = rows.isEmpty() || rows.get(0) == null ? new Object[]{0, 0, 0L} : rows.get(0);
        BigDecimal in = toBig(r[0]), out = toBig(r[1]);
        BigDecimal balance = accountRepository.findBySyndicIdOrderByActiveDescNameAsc(syndic.getId()).stream()
                .filter(TreasuryAccount::isActive)
                .filter(a -> accountId == null || a.getId().equals(accountId))
                .filter(a -> categoryId == null || (a.getCategory() != null && a.getCategory().getId().equals(categoryId)))
                .filter(a -> residenceId == null || (a.getResidence() != null && a.getResidence().getId().equals(residenceId)))
                .map(this::balanceOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        return com.example.solimus.dtos.syndic.accounting.TreasurySummaryDTO.builder()
                .from(start).to(end).totalIn(in).totalOut(out).net(in.subtract(out))
                .entryCount(r[2] == null ? 0 : ((Number) r[2]).longValue())
                .currentBalance(balance)
                .build();
    }

    // =========================================================================
    // TOUTES LES TRANSACTIONS (tous comptes)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<TreasuryEntryDTO> listAllEntries(Long accountId, Long categoryId, Long residenceId, Long budgetItemId,
                                                LocalDate from, LocalDate to, TreasuryEntryCategory type, String search,
                                                int page, int size) {
        return searchAllEntries(currentUser(), accountId, categoryId, residenceId, budgetItemId, from, to, type, search,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE))).map(this::toDto);
    }

    Page<TreasuryEntry> searchAllEntries(User syndic, Long accountId, Long categoryId, Long residenceId, Long budgetItemId,
                                         LocalDate from, LocalDate to, TreasuryEntryCategory type, String search,
                                         org.springframework.data.domain.Pageable pageable) {
        LocalDate start = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate end = to != null ? to : LocalDate.of(2999, 12, 31);
        if (start.isAfter(end)) {
            throw new BadRequestException("La date de début doit précéder la date de fin");
        }
        if (residenceId != null) ownedResidence(syndic, residenceId);
        String pattern = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return entryRepository.searchAll(syndic.getId(), accountId, categoryId, residenceId, budgetItemId, start, end,
                type, pattern, pageable);
    }

    // Catégories par défaut créées au premier accès : Banque, Caisse, Orange Money, Wave
    void ensureDefaultCategories(User syndic) {
        if (categoryRepository.existsBySyndicId(syndic.getId())) {
            return;
        }
        for (TreasuryAccountType nature : List.of(TreasuryAccountType.BANQUE, TreasuryAccountType.CAISSE,
                TreasuryAccountType.ORANGE_MONEY, TreasuryAccountType.WAVE)) {
            categoryRepository.save(TreasuryCategory.builder().syndic(syndic).name(nature.getLabel())
                    .nature(nature).system(true).active(true).build());
        }
    }

    // Catégorie choisie (id), sinon la catégorie de la nature donnée (créée si besoin, ex. FREE_MONEY)
    private TreasuryCategory resolveCategory(User syndic, Long categoryId, TreasuryAccountType nature) {
        ensureDefaultCategories(syndic);
        if (categoryId != null) {
            TreasuryCategory category = categoryRepository.findByIdAndSyndicId(categoryId, syndic.getId())
                    .orElseThrow(() -> new BadRequestException("Catégorie introuvable"));
            if (!category.isActive()) {
                throw new BadRequestException("La catégorie « " + category.getName() + " » est désactivée");
            }
            return category;
        }
        if (nature == null) {
            throw new BadRequestException("La catégorie du compte est obligatoire (categoryId)");
        }
        return categoryRepository.findFirstBySyndicIdAndNatureOrderBySystemDescIdAsc(syndic.getId(), nature)
                .orElseGet(() -> categoryRepository.save(TreasuryCategory.builder().syndic(syndic).name(nature.getLabel())
                        .nature(nature).system(false).active(true).build()));
    }

    private TreasuryCategoryDTO toDto(TreasuryCategory c, List<TreasuryAccount> accounts) {
        List<TreasuryAccount> mine = accounts.stream()
                .filter(TreasuryAccount::isActive)
                .filter(a -> a.getCategory() != null ? a.getCategory().getId().equals(c.getId())
                        : (c.isSystem() && a.getType() == c.getNature()))
                .toList();
        BigDecimal balance = mine.stream().map(this::balanceOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        return TreasuryCategoryDTO.builder()
                .id(c.getId()).name(c.getName()).nature(c.getNature())
                .natureLabel(c.getNature() != null ? c.getNature().getLabel() : null)
                .system(c.isSystem()).active(c.isActive())
                .accountCount(mine.size()).balance(balance)
                .build();
    }

    private static String cleanCategoryName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) throw new BadRequestException("Le nom de la catégorie est obligatoire");
        return clean;
    }

    // =========================================================================
    // RÈGLES ET OUTILS
    // =========================================================================

    private TreasuryAccount resolveAccount(User syndic, Long accountId, TreasuryAccountType methodType, boolean collection) {
        if (accountId != null) {
            TreasuryAccount chosen = accountRepository.findByIdAndSyndicId(accountId, syndic.getId())
                    .orElseThrow(() -> new BadRequestException("Compte de trésorerie introuvable"));
            if (!chosen.isActive()) {
                throw new BadRequestException("Le compte « " + chosen.getName() + " » est clôturé");
            }
            return chosen;
        }
        if (methodType != null) {
            var byType = accountRepository.findFirstBySyndicIdAndActiveTrueAndTypeOrderByIdAsc(syndic.getId(), methodType);
            if (byType.isPresent()) return byType.get();
        }
        var byDefault = collection
                ? accountRepository.findFirstBySyndicIdAndActiveTrueAndDefaultForCollectionsTrueOrderByIdAsc(syndic.getId())
                : accountRepository.findFirstBySyndicIdAndActiveTrueAndDefaultForPaymentsTrueOrderByIdAsc(syndic.getId());
        return byDefault
                .or(() -> accountRepository.findFirstBySyndicIdAndActiveTrueOrderByIdAsc(syndic.getId()))
                .orElseGet(() -> {
                    // Aucun compte : une Caisse est créée pour ne perdre aucune écriture (renommable ensuite)
                    TreasuryCategory caisseCategory = resolveCategory(syndic, null, TreasuryAccountType.CAISSE);
                    TreasuryAccount caisse = accountRepository.save(TreasuryAccount.builder()
                            .syndic(syndic).name("Caisse").category(caisseCategory).type(TreasuryAccountType.CAISSE)
                            .openingBalance(BigDecimal.ZERO).openingDate(LocalDate.now())
                            .defaultForCollections(true).defaultForPayments(true).active(true).build());
                    log.info("Compte « Caisse » créé automatiquement pour le syndic {}", syndic.getId());
                    return caisse;
                });
    }

    private void applyDefaults(TreasuryAccount account) {
        if (account.isDefaultForCollections()) {
            accountRepository.clearDefaultForCollections(account.getSyndic().getId(), account.getId());
        }
        if (account.isDefaultForPayments()) {
            accountRepository.clearDefaultForPayments(account.getSyndic().getId(), account.getId());
        }
    }

    private void assertCanSpend(TreasuryAccount account, BigDecimal amount) {
        if (account.getType() == TreasuryAccountType.BANQUE) {
            return; // découvert bancaire possible
        }
        BigDecimal balance = balanceOf(account);
        if (balance.compareTo(amount) < 0) {
            throw new BadRequestException("Solde insuffisant sur « " + account.getName() + " » : "
                    + balance.toPlainString() + " FCFA disponibles pour " + amount.toPlainString() + " FCFA. "
                    + "Approvisionnez le compte ou faites un virement interne.");
        }
    }

    private TreasuryEntry saveWithPieceNumber(TreasuryEntry entry) {
        TreasuryEntry saved = entryRepository.save(entry);
        if (saved.getPieceNumber() == null) {
            saved.setPieceNumber("PC-" + saved.getEntryDate().getYear() + "-" + String.format("%06d", saved.getId()));
            saved = entryRepository.save(saved);
        }
        return saved;
    }

    private TreasuryAccount ownedAccount(User syndic, Long id) {
        return accountRepository.findByIdAndSyndicId(id, syndic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Compte de trésorerie introuvable"));
    }

    private TreasuryAccount lockOwnedActiveAccount(User syndic, Long id) {
        ownedAccount(syndic, id);
        TreasuryAccount account = accountRepository.findByIdForUpdate(id).orElseThrow();
        if (!account.isActive()) {
            throw new BadRequestException("Le compte « " + account.getName() + " » est clôturé : aucune opération possible");
        }
        return account;
    }

    Residence ownedResidence(User syndic, Long residenceId) {
        Residence residence = residenceRepository.findById(residenceId)
                .orElseThrow(() -> new ResourceNotFoundException("Résidence introuvable"));
        if (residence.getSyndic() == null || !residence.getSyndic().getId().equals(syndic.getId())) {
            throw new BadRequestException("Cette résidence n'est pas gérée par vous");
        }
        return residence;
    }

    BudgetItem ownedBudgetItem(User syndic, Long budgetItemId) {
        BudgetItem item = budgetItemRepository.findById(budgetItemId)
                .orElseThrow(() -> new ResourceNotFoundException("Poste budgétaire introuvable"));
        Residence residence = item.getBudget() != null ? item.getBudget().getResidence() : null;
        if (residence == null || residence.getSyndic() == null || !residence.getSyndic().getId().equals(syndic.getId())) {
            throw new BadRequestException("Ce poste budgétaire n'appartient pas à vos résidences");
        }
        return item;
    }

    private static boolean isReversible(TreasuryEntry e) {
        return !e.isAutomatic() && e.getSourceKey() == null
                && (REVERSIBLE_CATEGORIES.contains(e.getCategory()) || e.getTransferRef() != null);
    }

    private static void checkAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("Le montant doit être positif");
        }
    }

    private static String cleanName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw new BadRequestException("Le nom du compte est obligatoire");
        }
        return clean;
    }

    private static String requiredLabel(String label) {
        String clean = label == null ? "" : label.trim();
        if (clean.isEmpty()) {
            throw new BadRequestException("Le libellé de l'opération est obligatoire");
        }
        return truncate(clean);
    }

    private static BigDecimal[] sums(List<Object[]> rows) {
        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
        }
        Object[] r = rows.get(0);
        return new BigDecimal[]{toBig(r[0]), toBig(r[1])};
    }

    static BigDecimal toBig(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        return new BigDecimal(o.toString());
    }

    static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static String truncate(String s) {
        return s == null || s.length() <= 255 ? s : s.substring(0, 255);
    }

    static String fullName(User u) {
        return u == null ? null : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
    }

    User currentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
    }

    TreasuryAccountDTO toDto(TreasuryAccount a) {
        BigDecimal[] s = sums(entryRepository.sumDebitCredit(a.getId()));
        BigDecimal opening = a.getOpeningBalance() == null ? BigDecimal.ZERO : a.getOpeningBalance();
        return TreasuryAccountDTO.builder()
                .id(a.getId()).name(a.getName())
                .categoryId(a.getCategory() != null ? a.getCategory().getId() : null)
                .categoryName(a.getCategory() != null ? a.getCategory().getName()
                        : (a.getType() != null ? a.getType().getLabel() : null))
                .type(a.getType())
                .typeLabel(a.getType() != null ? a.getType().getLabel() : null)
                .accountNumber(a.getAccountNumber())
                .residenceId(a.getResidence() != null ? a.getResidence().getId() : null)
                .residenceName(a.getResidence() != null ? a.getResidence().getName() : null)
                .openingBalance(opening).openingDate(a.getOpeningDate())
                .totalDebit(s[0]).totalCredit(s[1]).balance(opening.add(s[0]).subtract(s[1]))
                .defaultForCollections(a.isDefaultForCollections()).defaultForPayments(a.isDefaultForPayments())
                .active(a.isActive()).createdAt(a.getCreatedAt())
                .build();
    }

    TreasuryEntryDTO toDto(TreasuryEntry e) {
        return TreasuryEntryDTO.builder()
                .id(e.getId())
                .accountId(e.getAccount() != null ? e.getAccount().getId() : null)
                .accountName(e.getAccount() != null ? e.getAccount().getName() : null)
                .entryDate(e.getEntryDate()).pieceNumber(e.getPieceNumber()).invoiceNumber(e.getInvoiceNumber())
                .reference(e.getReference()).beneficiary(e.getBeneficiary()).label(e.getLabel()).dueDate(e.getDueDate())
                .debit(e.getDebit()).credit(e.getCredit())
                .category(e.getCategory()).categoryLabel(e.getCategory() != null ? e.getCategory().getLabel() : null)
                .residenceId(e.getResidence() != null ? e.getResidence().getId() : null)
                .residenceName(e.getResidence() != null ? e.getResidence().getName() : null)
                .coOwnerId(e.getCoOwner() != null ? e.getCoOwner().getId() : null)
                .coOwnerName(fullName(e.getCoOwner()))
                .providerId(e.getProvider() != null ? e.getProvider().getId() : null)
                .providerInvoiceId(e.getProviderInvoice() != null ? e.getProviderInvoice().getId() : null)
                .providerInvoiceReference(e.getProviderInvoice() != null ? e.getProviderInvoice().getReference() : null)
                .budgetItemId(e.getBudgetItem() != null ? e.getBudgetItem().getId() : null)
                .budgetItemLabel(e.getBudgetItem() != null ? e.getBudgetItem().getLibelle() : null)
                .transferRef(e.getTransferRef())
                .automatic(e.isAutomatic())
                .reversible(isReversible(e))
                .documentUrl(e.getDocumentKey() != null ? documentService.urlOf(e.getDocumentKey()) : null)
                .createdByName(fullName(e.getCreatedBy()))
                .createdAt(e.getCreatedAt())
                .build();
    }
}
