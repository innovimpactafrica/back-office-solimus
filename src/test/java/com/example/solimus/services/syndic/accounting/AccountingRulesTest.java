package com.example.solimus.services.syndic.accounting;

import com.example.solimus.dtos.syndic.accounting.BalanceDTO;
import com.example.solimus.dtos.syndic.accounting.CoverageDTO;
import com.example.solimus.dtos.syndic.accounting.InternalTransferRequestDTO;
import com.example.solimus.dtos.syndic.accounting.PayInvoiceRequestDTO;
import com.example.solimus.entities.InterventionRequest;
import com.example.solimus.entities.ProviderInvoice;
import com.example.solimus.entities.Residence;
import com.example.solimus.entities.TreasuryAccount;
import com.example.solimus.entities.TreasuryEntry;
import com.example.solimus.entities.User;
import com.example.solimus.enums.ProviderInvoiceStatus;
import com.example.solimus.enums.TreasuryAccountType;
import com.example.solimus.enums.TreasuryEntryCategory;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.repositories.AccountingQueryRepository;
import com.example.solimus.repositories.BudgetItemRepository;
import com.example.solimus.repositories.ProviderInvoiceRepository;
import com.example.solimus.repositories.ResidenceRepository;
import com.example.solimus.repositories.TreasuryAccountRepository;
import com.example.solimus.repositories.TreasuryEntryRepository;
import com.example.solimus.repositories.UserRepository;
import com.example.solimus.services.shared.PaymentProofDocumentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Règles comptables : soldes, découvert, virement interne, encaissement automatique, factures, balances, couverture. */
class AccountingRulesTest {

    private final TreasuryAccountRepository accounts = mock(TreasuryAccountRepository.class);
    private final TreasuryEntryRepository entries = mock(TreasuryEntryRepository.class);
    private final ProviderInvoiceRepository invoices = mock(ProviderInvoiceRepository.class);
    private final AccountingQueryRepository accountingQueries = mock(AccountingQueryRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final List<TreasuryEntry> saved = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong(100);
    private TreasuryService treasury;
    private ProviderInvoiceService invoiceService;
    private AccountingService accounting;
    private User syndic;
    private TreasuryAccount caisse;
    private TreasuryAccount banque;
    private BudgetItemRepository budgetItems;
    private com.example.solimus.repositories.TreasuryCategoryRepository categories;
    private com.example.solimus.entities.BudgetItem item;

    @BeforeEach
    void setUp() {
        syndic = new User();
        syndic.setId(65L);
        syndic.setEmail("syndic@example.test");
        when(users.findByEmail("syndic@example.test")).thenReturn(Optional.of(syndic));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("syndic@example.test", null, List.of()));
        caisse = account(1L, "Caisse", TreasuryAccountType.CAISSE, "10000");
        banque = account(2L, "Banque", TreasuryAccountType.BANQUE, "0");
        when(entries.save(any())).thenAnswer(inv -> {
            TreasuryEntry e = inv.getArgument(0);
            if (e.getId() == null) e.setId(ids.incrementAndGet());
            if (!saved.contains(e)) saved.add(e);
            return e;
        });
        when(entries.sumDebitCredit(anyLong())).thenAnswer(inv -> {
            long accountId = inv.getArgument(0);
            BigDecimal d = BigDecimal.ZERO, c = BigDecimal.ZERO;
            for (TreasuryEntry e : saved) {
                if (e.getAccount().getId() == accountId) { d = d.add(e.getDebit()); c = c.add(e.getCredit()); }
            }
            List<Object[]> rows = new ArrayList<>();
            rows.add(new Object[]{d, c});
            return rows;
        });
        when(accounts.save(any())).thenAnswer(inv -> {
            TreasuryAccount a = inv.getArgument(0);
            if (a.getId() == null) a.setId(ids.incrementAndGet());
            return a;
        });
        when(invoices.save(any())).thenAnswer(inv -> {
            ProviderInvoice i = inv.getArgument(0);
            if (i.getId() == null) i.setId(ids.incrementAndGet());
            return i;
        });
        PaymentProofDocumentService docs = mock(PaymentProofDocumentService.class);
        budgetItems = mock(BudgetItemRepository.class);
        categories = mock(com.example.solimus.repositories.TreasuryCategoryRepository.class);
        when(categories.existsBySyndicId(anyLong())).thenReturn(true);
        com.example.solimus.repositories.SyndicWalletTransactionRepository legacy = mock(com.example.solimus.repositories.SyndicWalletTransactionRepository.class);
        when(legacy.sumByBudgetItemId(anyLong())).thenReturn(BigDecimal.ZERO);
        when(entries.sumNetOutflowByBudgetItemId(anyLong(), any())).thenAnswer(inv -> {
            long itemId = inv.getArgument(0);
            BigDecimal net = BigDecimal.ZERO;
            for (TreasuryEntry e : saved) {
                if (e.getBudgetItem() != null && e.getBudgetItem().getId() == itemId) net = net.add(e.getCredit()).subtract(e.getDebit());
            }
            return net;
        });
        treasury = new TreasuryService(accounts, entries, mock(ResidenceRepository.class), budgetItems, users, docs, categories, legacy);
        // Poste budgétaire 7 (« Entretien », 5000 prévus) d'un budget ACTIF de la résidence 1
        Residence residence = new Residence();
        residence.setId(1L);
        residence.setName("Orchide");
        residence.setSyndic(syndic);
        com.example.solimus.entities.Budget budget = new com.example.solimus.entities.Budget();
        budget.setId(3L);
        budget.setResidence(residence);
        budget.setStatus(com.example.solimus.enums.BudgetStatus.ACTIVE);
        item = new com.example.solimus.entities.BudgetItem();
        item.setId(7L);
        item.setLibelle("Entretien");
        item.setMontant(new BigDecimal("5000"));
        item.setBudget(budget);
        when(budgetItems.findById(7L)).thenReturn(Optional.of(item));
        invoiceService = new ProviderInvoiceService(invoices, entries, treasury, users, docs, mock(com.example.solimus.repositories.ProviderProfileRepository.class));
        accounting = new AccountingService(accountingQueries, invoices, treasury);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private TreasuryAccount account(long id, String name, TreasuryAccountType type, String opening) {
        TreasuryAccount a = TreasuryAccount.builder().id(id).syndic(syndic).name(name).type(type)
                .openingBalance(new BigDecimal(opening)).active(true).build();
        when(accounts.findByIdAndSyndicId(id, 65L)).thenReturn(Optional.of(a));
        when(accounts.findByIdForUpdate(id)).thenReturn(Optional.of(a));
        return a;
    }

    private TreasuryEntry op(long accountId, TreasuryEntryCategory category, String amount) {
        if (category == TreasuryEntryCategory.DEPENSE) {
            treasury.recordExpense(accountId, 7L, new BigDecimal(amount), LocalDate.now(), "Dépense test",
                    null, null, null, null, null, null);
        } else {
            treasury.recordOperation(accountId, category, new BigDecimal(amount), LocalDate.now(), "Opération test",
                    null, null, null, null, null, null, null, null);
        }
        return saved.get(saved.size() - 1);
    }

    @Test
    void balance_isOpeningPlusDebitsMinusCredits_andGetsAPieceNumber() {
        TreasuryEntry topUp = op(1L, TreasuryEntryCategory.APPROVISIONNEMENT, "5000");
        op(1L, TreasuryEntryCategory.DEPENSE, "3000");

        assertThat(topUp.getDebit()).isEqualByComparingTo("5000");
        assertThat(topUp.getPieceNumber()).startsWith("PC-" + LocalDate.now().getYear() + "-");
        assertThat(treasury.balanceOf(caisse)).isEqualByComparingTo("12000"); // 10000 + 5000 − 3000
    }

    @Test
    void cashAccountCannotGoNegative_butBankCan() {
        assertThatThrownBy(() -> op(1L, TreasuryEntryCategory.DEPENSE, "10001"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("Solde insuffisant");
        op(2L, TreasuryEntryCategory.DEPENSE, "50000");
        assertThat(treasury.balanceOf(banque)).isEqualByComparingTo("-50000");
    }

    @Test
    void manualOperationsCannotFakeChargeCollectionsOrInvoicePayments() {
        assertThatThrownBy(() -> op(1L, TreasuryEntryCategory.ENCAISSEMENT_CHARGES, "100"))
                .isInstanceOf(BadRequestException.class);
        // Une dépense sans poste budgétaire ne passe pas par le formulaire d'opération
        assertThatThrownBy(() -> treasury.recordOperation(1L, TreasuryEntryCategory.DEPENSE, BigDecimal.TEN, null, "x",
                null, null, null, null, null, null, null, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> op(1L, TreasuryEntryCategory.PAIEMENT_FACTURE, "100"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void internalTransfer_movesMoneyBetweenTwoAccounts_withOneReference() {
        InternalTransferRequestDTO dto = new InternalTransferRequestDTO();
        dto.setFromAccountId(1L);
        dto.setToAccountId(2L);
        dto.setAmount(new BigDecimal("4000"));

        var result = treasury.transfer(dto);

        assertThat(treasury.balanceOf(caisse)).isEqualByComparingTo("6000");
        assertThat(treasury.balanceOf(banque)).isEqualByComparingTo("4000");
        assertThat(result.getOutgoing().getCategory()).isEqualTo(TreasuryEntryCategory.VIREMENT_INTERNE_SORTIE);
        assertThat(result.getIncoming().getCategory()).isEqualTo(TreasuryEntryCategory.VIREMENT_INTERNE_ENTREE);
        assertThat(saved).allMatch(e -> result.getTransferRef().equals(e.getTransferRef()));

        dto.setAmount(new BigDecimal("999999"));
        assertThatThrownBy(() -> treasury.transfer(dto)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void chargeCollection_goesToTheAccountOfThePaymentMethod_onlyOnce() {
        TreasuryAccount wave = account(3L, "Wave syndic", TreasuryAccountType.WAVE, "0");
        when(accounts.findFirstBySyndicIdAndActiveTrueAndTypeOrderByIdAsc(65L, TreasuryAccountType.WAVE)).thenReturn(Optional.of(wave));
        when(entries.existsBySourceKey("CPY-000055")).thenReturn(false, true);

        treasury.recordChargeCollection(syndic, new Residence(), new User(), new BigDecimal("45000"), "CPY-000055",
                "Encaissement charges", null, TreasuryAccountType.WAVE);
        treasury.recordChargeCollection(syndic, new Residence(), new User(), new BigDecimal("45000"), "CPY-000055",
                "Encaissement charges", null, TreasuryAccountType.WAVE);

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getAccount()).isSameAs(wave);
        assertThat(saved.get(0).getDebit()).isEqualByComparingTo("45000");
        assertThat(saved.get(0).isAutomatic()).isTrue();
    }

    @Test
    void chargeCollection_withoutAnyAccount_createsACaisse() {
        User other = new User();
        other.setId(77L);
        treasury.recordChargeCollection(other, null, null, new BigDecimal("1000"), "ECP-000001", "Encaissement", null, null);

        ArgumentCaptor<TreasuryAccount> created = ArgumentCaptor.forClass(TreasuryAccount.class);
        verify(accounts).save(created.capture());
        assertThat(created.getValue().getType()).isEqualTo(TreasuryAccountType.CAISSE);
        assertThat(created.getValue().isDefaultForCollections()).isTrue();
        assertThat(saved).hasSize(1);
    }

    @Test
    void invoicePayment_canBePartial_thenComplete_andNeverExceedsTheRemaining() {
        ProviderInvoice invoice = ProviderInvoice.builder().id(9L).syndic(syndic).supplierName("Plomberie Diop")
                .invoiceNumber("F-12").label("Réparation").amount(new BigDecimal("8000")).paidAmount(BigDecimal.ZERO)
                .status(ProviderInvoiceStatus.A_PAYER).build();
        when(invoices.findByIdAndSyndicId(9L, 65L)).thenReturn(Optional.of(invoice));
        when(invoices.findByIdForUpdate(9L)).thenReturn(Optional.of(invoice));
        PayInvoiceRequestDTO pay = new PayInvoiceRequestDTO();
        pay.setTreasuryAccountId(1L);
        pay.setAmount(new BigDecimal("3000"));

        assertThat(invoiceService.pay(9L, pay).getStatus()).isEqualTo(ProviderInvoiceStatus.PARTIELLEMENT_PAYEE);
        pay.setAmount(new BigDecimal("5001"));
        assertThatThrownBy(() -> invoiceService.pay(9L, pay)).isInstanceOf(BadRequestException.class);
        pay.setAmount(null); // reste à payer
        assertThat(invoiceService.pay(9L, pay).getStatus()).isEqualTo(ProviderInvoiceStatus.PAYEE);

        assertThat(treasury.balanceOf(caisse)).isEqualByComparingTo("2000"); // 10000 − 3000 − 5000
        assertThat(saved).allMatch(e -> e.getCategory() == TreasuryEntryCategory.PAIEMENT_FACTURE && e.getProviderInvoice() == invoice);
    }

    @Test
    void syndicTravauxPayment_createsTheInterventionInvoice_andRecordsThePayment() {
        when(accounts.findFirstBySyndicIdAndActiveTrueAndDefaultForPaymentsTrueOrderByIdAsc(65L)).thenReturn(Optional.of(banque));
        when(invoices.findFirstByInterventionRequestIdAndStatusNot(eq(51L), any())).thenReturn(Optional.empty());
        User provider = new User();
        provider.setId(9L);
        provider.setFirstName("Awa");
        provider.setLastName("Diop");
        InterventionRequest request = new InterventionRequest();
        request.setId(51L);
        request.setTitle("Fuite hall");
        request.setReference("INT-2026-051");
        request.setTotalAmount(new BigDecimal("47200"));

        invoiceService.recordSyndicTravauxPayment(request, syndic, provider, new BigDecimal("10000"), "PAY-000001",
                null, LocalDate.now(), "Acompte");

        ArgumentCaptor<ProviderInvoice> invoice = ArgumentCaptor.forClass(ProviderInvoice.class);
        verify(invoices, org.mockito.Mockito.atLeastOnce()).save(invoice.capture());
        ProviderInvoice created = invoice.getValue();
        assertThat(created.getAmount()).isEqualByComparingTo("47200");
        assertThat(created.getPaidAmount()).isEqualByComparingTo("10000");
        assertThat(created.getStatus()).isEqualTo(ProviderInvoiceStatus.PARTIELLEMENT_PAYEE);
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getAccount()).isSameAs(banque);
        assertThat(saved.get(0).getCredit()).isEqualByComparingTo("10000");
    }

    @Test
    void coOwnerBalance_mergesRegularAndExceptionalCalls() {
        List<Object[]> regular = new ArrayList<>();
        regular.add(new Object[]{67L, "Rama", "Wélé", new BigDecimal("26"), new BigDecimal("25")});
        regular.add(new Object[]{68L, "Lama", "Fall", new BigDecimal("32"), new BigDecimal("40")});
        List<Object[]> exceptional = new ArrayList<>();
        exceptional.add(new Object[]{67L, "Rama", "Wélé", new BigDecimal("10"), BigDecimal.ZERO});
        when(accountingQueries.regularByCoOwner(65L, null)).thenReturn(regular);
        when(accountingQueries.exceptionalByCoOwner(65L, null)).thenReturn(exceptional);

        BalanceDTO balance = accounting.coOwnerBalance(null, null);

        var rama = balance.getRows().stream().filter(r -> r.getPartyId() == 67L).findFirst().orElseThrow();
        assertThat(rama.getAccountNumber()).isEqualTo("450-000067");
        assertThat(rama.getMovementsDebit()).isEqualByComparingTo("36");
        assertThat(rama.getMovementsCredit()).isEqualByComparingTo("25");
        assertThat(rama.getBalanceDebit()).isEqualByComparingTo("11");
        var lama = balance.getRows().stream().filter(r -> r.getPartyId() == 68L).findFirst().orElseThrow();
        assertThat(lama.getBalanceCredit()).isEqualByComparingTo("8"); // avance
        assertThat(balance.getTotalBalanceDebit()).isEqualByComparingTo("11");
        assertThat(balance.getTotalBalanceCredit()).isEqualByComparingTo("8");
    }

    @Test
    void coverage_isTreasuryPlusUnpaidChargesMinusInvoicesToPay() {
        when(accounts.findBySyndicIdOrderByActiveDescNameAsc(65L)).thenReturn(List.of(caisse, banque));
        when(accountingQueries.regularOutstanding(65L, null)).thenReturn(new BigDecimal("223"));
        when(accountingQueries.exceptionalOutstanding(65L, null)).thenReturn(new BigDecimal("77"));
        when(invoices.sumRemaining(65L, null)).thenReturn(new BigDecimal("4000"));

        CoverageDTO coverage = accounting.coverage(null);

        assertThat(coverage.getTreasury()).isEqualByComparingTo("10000");
        assertThat(coverage.getUnpaidChargeCalls()).isEqualByComparingTo("300");
        assertThat(coverage.getProviderInvoicesToPay()).isEqualByComparingTo("4000");
        assertThat(coverage.getCoverageBalance()).isEqualByComparingTo("6300"); // 10000 + 300 − 4000
    }

    @Test
    void reversal_cancelsAManualOperationOnce_butNotAnAutomaticEntry() {
        TreasuryEntry expense = op(1L, TreasuryEntryCategory.DEPENSE, "2000");
        when(entries.findById(expense.getId())).thenReturn(Optional.of(expense));

        treasury.reverse(expense.getId(), "erreur de saisie");
        assertThat(treasury.balanceOf(caisse)).isEqualByComparingTo("10000");

        when(entries.existsBySourceKey("EXT-" + expense.getId())).thenReturn(true);
        assertThatThrownBy(() -> treasury.reverse(expense.getId(), null)).isInstanceOf(BadRequestException.class);

        TreasuryEntry automatic = TreasuryEntry.builder().id(500L).account(caisse).automatic(true).sourceKey("CPY-1")
                .category(TreasuryEntryCategory.ENCAISSEMENT_CHARGES).debit(BigDecimal.TEN).credit(BigDecimal.ZERO).label("x").build();
        when(entries.findById(500L)).thenReturn(Optional.of(automatic));
        assertThatThrownBy(() -> treasury.reverse(500L, null)).isInstanceOf(BadRequestException.class);
        verify(accounts, never()).findByIdForUpdate(isNull());
    }

    @Test
    void expense_hitsTheAccountAndTheBudget_andFlagsAnOverrun() {
        var first = treasury.recordExpense(1L, 7L, new BigDecimal("3000"), null, "Achat ampoules", null, null, null, null, null, null);
        assertThat(first.getAccountBalance()).isEqualByComparingTo("7000");
        assertThat(first.getRealizedAmount()).isEqualByComparingTo("3000");
        assertThat(first.getRemainingAmount()).isEqualByComparingTo("2000");
        assertThat(first.isOverBudget()).isFalse();
        assertThat(first.getEntry().getBudgetItemId()).isEqualTo(7L);

        var second = treasury.recordExpense(1L, 7L, new BigDecimal("2500"), null, "Peinture", null, null, null, null, null, null);
        assertThat(second.isOverBudget()).isTrue();
        assertThat(second.getWarning()).contains("500 FCFA");
    }

    @Test
    void expense_isRefusedOnAClosedBudget_orFromAnAccountOfAnotherResidence() {
        item.getBudget().setStatus(com.example.solimus.enums.BudgetStatus.CLOSED);
        assertThatThrownBy(() -> op(1L, TreasuryEntryCategory.DEPENSE, "100"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("n'est pas actif");

        item.getBudget().setStatus(com.example.solimus.enums.BudgetStatus.ACTIVE);
        Residence other = new Residence();
        other.setId(2L);
        other.setName("Atlantika");
        caisse.setResidence(other);
        assertThatThrownBy(() -> op(1L, TreasuryEntryCategory.DEPENSE, "100"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("réservé à la résidence");
    }

    @Test
    void balancesByCategory_sumsTheActiveAccountsOfEachCategory() {
        com.example.solimus.entities.TreasuryCategory cCaisse = com.example.solimus.entities.TreasuryCategory.builder()
                .id(11L).syndic(syndic).name("Caisse").nature(TreasuryAccountType.CAISSE).system(true).active(true).build();
        com.example.solimus.entities.TreasuryCategory cBanque = com.example.solimus.entities.TreasuryCategory.builder()
                .id(12L).syndic(syndic).name("Banque").nature(TreasuryAccountType.BANQUE).system(true).active(true).build();
        caisse.setCategory(cCaisse);
        banque.setCategory(cBanque);
        TreasuryAccount caisse2 = account(4L, "Caisse annexe", TreasuryAccountType.CAISSE, "2500");
        caisse2.setCategory(cCaisse);
        TreasuryAccount closed = account(5L, "Ancienne caisse", TreasuryAccountType.CAISSE, "99999");
        closed.setCategory(cCaisse);
        closed.setActive(false);
        when(accounts.findBySyndicIdOrderByActiveDescNameAsc(65L)).thenReturn(List.of(caisse, banque, caisse2, closed));
        when(categories.findBySyndicIdOrderBySystemDescNameAsc(65L)).thenReturn(List.of(cBanque, cCaisse));

        var result = treasury.balancesByCategory(null);

        assertThat(result.getTotalBalance()).isEqualByComparingTo("12500");
        var caisseRow = result.getCategories().stream().filter(c -> c.getId() == 11L).findFirst().orElseThrow();
        assertThat(caisseRow.getBalance()).isEqualByComparingTo("12500");
        assertThat(caisseRow.getAccountCount()).isEqualTo(2);
    }
}
