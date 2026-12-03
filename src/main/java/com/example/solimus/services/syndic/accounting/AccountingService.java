package com.example.solimus.services.syndic.accounting;

import com.example.solimus.dtos.syndic.accounting.BalanceDTO;
import com.example.solimus.dtos.syndic.accounting.BalanceRowDTO;
import com.example.solimus.dtos.syndic.accounting.CoverageDTO;
import com.example.solimus.dtos.syndic.accounting.TreasuryAccountDTO;
import com.example.solimus.entities.User;
import com.example.solimus.repositories.AccountingQueryRepository;
import com.example.solimus.repositories.ProviderInvoiceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * États comptables du syndic.
 * <ul>
 *   <li><b>Balance copropriétaires</b> (comptes 450) : Mouvements Débit = charges appelées (quote-parts +
 *       pénalités, appels exceptionnels activés) ; Mouvements Crédit = paiements reçus ; Solde Débit = reste dû,
 *       Solde Crédit = avance.</li>
 *   <li><b>Balance prestataires</b> (comptes 401) : Mouvements Crédit = factures enregistrées ; Mouvements Débit
 *       = paiements ; Solde Crédit = reste à payer, Solde Débit = avance versée.</li>
 *   <li><b>Solde de couverture</b> = Trésorerie (Σ comptes actifs) + Impayés appels de charges − Factures à payer.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AccountingService {

    private final AccountingQueryRepository accountingQueryRepository;
    private final ProviderInvoiceRepository invoiceRepository;
    private final TreasuryService treasuryService;

    @Transactional(readOnly = true)
    public BalanceDTO coOwnerBalance(Long residenceId, String search) {
        User syndic = treasuryService.currentUser();
        if (residenceId != null) treasuryService.ownedResidence(syndic, residenceId);
        Map<Long, BalanceRowDTO> rows = new LinkedHashMap<>();
        List<Object[]> all = new ArrayList<>(accountingQueryRepository.regularByCoOwner(syndic.getId(), residenceId));
        all.addAll(accountingQueryRepository.exceptionalByCoOwner(syndic.getId(), residenceId));
        for (Object[] r : all) {
            Long id = ((Number) r[0]).longValue();
            BalanceRowDTO row = rows.computeIfAbsent(id, k -> BalanceRowDTO.builder()
                    .accountNumber("450-" + String.format("%06d", k)).partyId(k)
                    .name(((r[1] == null ? "" : r[1]) + " " + (r[2] == null ? "" : r[2])).trim())
                    .movementsDebit(BigDecimal.ZERO).movementsCredit(BigDecimal.ZERO).build());
            row.setMovementsDebit(row.getMovementsDebit().add(TreasuryService.toBig(r[3])));
            row.setMovementsCredit(row.getMovementsCredit().add(TreasuryService.toBig(r[4])));
        }
        return build("Balance copropriétaires", residenceId, filter(rows.values(), search));
    }

    @Transactional(readOnly = true)
    public BalanceDTO providerBalance(Long residenceId, String search) {
        User syndic = treasuryService.currentUser();
        if (residenceId != null) treasuryService.ownedResidence(syndic, residenceId);
        List<BalanceRowDTO> rows = new ArrayList<>();
        for (Object[] r : invoiceRepository.balanceBySupplier(syndic.getId(), residenceId)) {
            Long providerId = r[0] == null ? null : ((Number) r[0]).longValue();
            String name = r[1] == null ? "" : r[1].toString();
            rows.add(BalanceRowDTO.builder()
                    .accountNumber(providerId != null ? "401-" + String.format("%06d", providerId) : "401-EXT-" + accountSuffix(name))
                    .partyId(providerId).name(name)
                    // Fournisseur : les paiements au débit, les factures au crédit
                    .movementsDebit(TreasuryService.toBig(r[3]))
                    .movementsCredit(TreasuryService.toBig(r[2]))
                    .build());
        }
        return build("Balance prestataires", residenceId, filter(rows, search));
    }

    @Transactional
    public CoverageDTO coverage(Long residenceId) {
        User syndic = treasuryService.currentUser();
        if (residenceId != null) treasuryService.ownedResidence(syndic, residenceId);
        List<TreasuryAccountDTO> accounts = treasuryService.activeAccounts(syndic, residenceId);
        BigDecimal treasury = accounts.stream().map(TreasuryAccountDTO::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal regular = nonNull(accountingQueryRepository.regularOutstanding(syndic.getId(), residenceId));
        BigDecimal exceptional = nonNull(accountingQueryRepository.exceptionalOutstanding(syndic.getId(), residenceId));
        BigDecimal unpaidCharges = regular.add(exceptional);
        BigDecimal invoicesToPay = nonNull(invoiceRepository.sumRemaining(syndic.getId(), residenceId));
        return CoverageDTO.builder()
                .residenceId(residenceId)
                .treasury(treasury)
                .unpaidChargeCalls(unpaidCharges)
                .unpaidRegularCharges(regular)
                .unpaidExceptionalCharges(exceptional)
                .providerInvoicesToPay(invoicesToPay)
                .unpaidInvoiceCount(invoiceRepository.countUnpaid(syndic.getId(), residenceId))
                .coverageBalance(treasury.add(unpaidCharges).subtract(invoicesToPay))
                .formula("Trésorerie + Impayés appels de charges − Factures prestataires à payer")
                .accounts(accounts)
                .balancesByCategory(treasuryService.balancesByCategory(syndic, residenceId).getCategories())
                .build();
    }

    private static List<BalanceRowDTO> filter(java.util.Collection<BalanceRowDTO> rows, String search) {
        String s = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);
        return rows.stream()
                .filter(r -> s == null || (r.getName() != null && r.getName().toLowerCase(Locale.ROOT).contains(s))
                        || r.getAccountNumber().toLowerCase(Locale.ROOT).contains(s))
                .sorted(Comparator.comparing(r -> r.getName() == null ? "" : r.getName().toLowerCase(Locale.ROOT)))
                .toList();
    }

    private static BalanceDTO build(String title, Long residenceId, List<BalanceRowDTO> rows) {
        BigDecimal md = BigDecimal.ZERO, mc = BigDecimal.ZERO, sd = BigDecimal.ZERO, sc = BigDecimal.ZERO;
        for (BalanceRowDTO r : rows) {
            BigDecimal net = r.getMovementsDebit().subtract(r.getMovementsCredit());
            r.setBalanceDebit(net.signum() > 0 ? net : BigDecimal.ZERO);
            r.setBalanceCredit(net.signum() < 0 ? net.negate() : BigDecimal.ZERO);
            md = md.add(r.getMovementsDebit());
            mc = mc.add(r.getMovementsCredit());
            sd = sd.add(r.getBalanceDebit());
            sc = sc.add(r.getBalanceCredit());
        }
        return BalanceDTO.builder().title(title).editedOn(LocalDate.now()).residenceId(residenceId).rows(rows)
                .totalMovementsDebit(md).totalMovementsCredit(mc).totalBalanceDebit(sd).totalBalanceCredit(sc).build();
    }

    private static String accountSuffix(String name) {
        String clean = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return clean.isEmpty() ? "DIVERS" : clean.substring(0, Math.min(8, clean.length()));
    }

    private static BigDecimal nonNull(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }
}
