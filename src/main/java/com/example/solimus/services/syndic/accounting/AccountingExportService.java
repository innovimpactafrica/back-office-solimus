package com.example.solimus.services.syndic.accounting;

import com.example.solimus.entities.Budget;
import com.example.solimus.entities.BudgetItem;
import com.example.solimus.entities.InterventionPaymentProof;
import com.example.solimus.entities.Residence;
import com.example.solimus.entities.TreasuryEntry;
import com.example.solimus.entities.User;
import com.example.solimus.enums.BudgetStatus;
import com.example.solimus.enums.ProofStatus;
import com.example.solimus.enums.TreasuryEntryCategory;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.exceptions.ResourceNotFoundException;
import com.example.solimus.repositories.BudgetRepository;
import com.example.solimus.repositories.InterventionPaymentProofRepository;
import com.example.solimus.utils.ExcelExportUtil;
import com.example.solimus.utils.PdfExportUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Exports de la comptabilité du syndic : transactions des comptes de trésorerie et budget d'une résidence
 * (Excel ou PDF au choix), preuves de paiement des travaux (PDF).
 */
@Service
@RequiredArgsConstructor
public class AccountingExportService {

    private static final int MAX_ROWS = 20000;
    private static final String HEADER_COLOR = "1F4E79";
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final TreasuryService treasuryService;
    private final BudgetRepository budgetRepository;
    private final InterventionPaymentProofRepository proofRepository;

    public enum Format {
        EXCEL, PDF;

        /** excel, xlsx, pdf (insensible à la casse). */
        public static Format parse(String value) {
            String v = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
            return switch (v) {
                case "excel", "xlsx", "xls" -> EXCEL;
                case "pdf" -> PDF;
                default -> throw new BadRequestException("Format d'export inconnu : « " + value + " » (EXCEL ou PDF)");
            };
        }
    }

    /** Fichier prêt à télécharger. */
    public record ExportFile(byte[] content, String fileName, String contentType) {
    }

    // =========================================================================
    // TRANSACTIONS (tous comptes ou un compte, filtrables par résidence, poste, période)
    // =========================================================================

    @Transactional(readOnly = true)
    public ExportFile exportTransactions(Format format, Long accountId, Long categoryId, Long residenceId, Long budgetItemId,
                                         LocalDate from, LocalDate to, TreasuryEntryCategory type, String search) {
        User syndic = treasuryService.currentUser();
        List<TreasuryEntry> entries = treasuryService.searchAllEntries(syndic, accountId, categoryId, residenceId, budgetItemId,
                from, to, type, search, PageRequest.of(0, MAX_ROWS)).getContent();
        String[] headers = {"Date", "N° pièce", "N° facture", "Référence", "Bénéficiaire", "Libellé", "Échéance",
                "Compte", "Résidence", "Débit", "Crédit"};
        List<Object[]> rows = new ArrayList<>();
        BigDecimal debit = BigDecimal.ZERO, credit = BigDecimal.ZERO;
        for (TreasuryEntry e : entries) {
            rows.add(new Object[]{e.getEntryDate(), e.getPieceNumber(), e.getInvoiceNumber(), e.getReference(),
                    e.getBeneficiary(), e.getLabel(), e.getDueDate(), e.getAccount().getName(),
                    e.getResidence() != null ? e.getResidence().getName() : null, e.getDebit(), e.getCredit()});
            debit = debit.add(e.getDebit());
            credit = credit.add(e.getCredit());
        }
        rows.add(new Object[]{null, null, null, null, null, "TOTAL", null, null, null, debit, credit});
        rows.add(new Object[]{null, null, null, null, null, "SOLDE DE LA PÉRIODE (débit − crédit)", null, null, null,
                debit.subtract(credit), null});
        String filters = "Période : " + (from != null ? from : "début") + " → " + (to != null ? to : "aujourd'hui")
                + " · " + entries.size() + " écriture(s) · Débit = encaissement, Crédit = décaissement";
        return build(format, "Transactions de trésorerie", "Journal des comptes", filters, "transactions", headers, rows,
                Set.of(9, 10));
    }

    // =========================================================================
    // BUDGET D'UNE RÉSIDENCE (prévu / réalisé / écart / % de réalisation)
    // =========================================================================

    @Transactional(readOnly = true)
    public ExportFile exportBudget(Format format, Long residenceId, Integer year) {
        User syndic = treasuryService.currentUser();
        if (residenceId == null) throw new BadRequestException("La résidence est obligatoire");
        Residence residence = treasuryService.ownedResidence(syndic, residenceId);
        int exercice = year != null ? year : LocalDate.now().getYear();
        Budget budget = budgetRepository.findByResidenceIdAndAnnee(residenceId, exercice)
                .orElseThrow(() -> new ResourceNotFoundException("Aucun budget " + exercice + " pour " + residence.getName()));

        String[] headers = {"Poste budgétaire", "Prévu", "Réalisé", "Écart (prévu − réalisé)", "% réalisation"};
        List<Object[]> rows = new ArrayList<>();
        BigDecimal planned = BigDecimal.ZERO, realized = BigDecimal.ZERO;
        for (BudgetItem item : budget.getItems()) {
            BigDecimal p = item.getMontant() == null ? BigDecimal.ZERO : item.getMontant();
            BigDecimal r = treasuryService.realizedOf(item);
            rows.add(new Object[]{item.getLibelle(), p, r, p.subtract(r), percent(r, p)});
            planned = planned.add(p);
            realized = realized.add(r);
        }
        rows.add(new Object[]{"TOTAL", planned, realized, planned.subtract(realized), percent(realized, planned)});
        String subtitle = "Budget " + exercice + " — " + residence.getName()
                + (budget.getReference() != null ? " (" + budget.getReference() + ")" : "");
        String filters = "Statut : " + statusLabel(budget.getStatus())
                + " · Réalisé = dépenses et factures payées depuis les comptes de trésorerie, imputées au poste";
        return build(format, "Suivi budgétaire", subtitle, filters, "budget-" + exercice, headers, rows, Set.of(1, 2, 3));
    }

    // =========================================================================
    // PREUVES DE PAIEMENT DES TRAVAUX (PDF)
    // =========================================================================

    @Transactional(readOnly = true)
    public ExportFile exportTravauxPaymentProofsForSyndic(Long residenceId, ProofStatus status, LocalDate from, LocalDate to) {
        User syndic = treasuryService.currentUser();
        if (residenceId != null) treasuryService.ownedResidence(syndic, residenceId);
        LocalDate[] period = period(from, to);
        List<InterventionPaymentProof> proofs = proofRepository.findForSyndicExport(syndic.getId(), residenceId, status,
                period[0].atStartOfDay(), period[1].plusDays(1).atStartOfDay());
        return proofsPdf(proofs, "Preuves de paiement des travaux", from, to, status);
    }

    @Transactional(readOnly = true)
    public ExportFile exportTravauxPaymentProofsForProvider(ProofStatus status, LocalDate from, LocalDate to) {
        User provider = treasuryService.currentUser();
        LocalDate[] period = period(from, to);
        List<InterventionPaymentProof> proofs = proofRepository.findForProviderExport(provider.getId(), status,
                period[0].atStartOfDay(), period[1].plusDays(1).atStartOfDay());
        return proofsPdf(proofs, "Paiements de travaux reçus", from, to, status);
    }

    private ExportFile proofsPdf(List<InterventionPaymentProof> proofs, String subtitle, LocalDate from, LocalDate to,
                                 ProofStatus status) {
        String[] headers = {"Référence", "Déposée le", "Intervention", "Résidence", "Type", "Payeur", "Prestataire",
                "Moyen", "Payé le", "Montant", "Statut", "Réf. paiement"};
        List<Object[]> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (InterventionPaymentProof p : proofs) {
            rows.add(new Object[]{p.getReference(), p.getSubmittedAt(),
                    p.getInterventionRequest() != null ? p.getInterventionRequest().getTitle() : null,
                    p.getInterventionRequest() != null && p.getInterventionRequest().getResidence() != null
                            ? p.getInterventionRequest().getResidence().getName() : null,
                    p.getType() == null ? null : (p.getType().name().equals("ACOMPTE") ? "Acompte" : "Solde"),
                    TreasuryService.fullName(p.getPayer()), TreasuryService.fullName(p.getProvider()),
                    p.getPaymentMethod() != null ? p.getPaymentMethod().getLabel() : null,
                    p.getPaymentDate(), p.getAmount(),
                    p.getStatus() != null ? p.getStatus().getLabel() : null, p.getPaymentReference()});
            if (p.getStatus() == ProofStatus.VALIDATED && p.getAmount() != null) total = total.add(p.getAmount());
        }
        rows.add(new Object[]{"TOTAL CONFIRMÉ", null, null, null, null, null, null, null, null, total, null, null});
        String filters = "Période : " + (from != null ? from : "début") + " → " + (to != null ? to : "aujourd'hui")
                + (status != null ? " · Statut : " + status.getLabel() : "") + " · " + proofs.size() + " preuve(s)";
        return build(Format.PDF, "Solimus", subtitle, filters, "preuves-paiement-travaux", headers, rows, Set.of(9));
    }

    // =========================================================================
    // OUTILS
    // =========================================================================

    private static ExportFile build(Format format, String title, String subtitle, String filters, String baseName,
                                    String[] headers, List<Object[]> rows, Set<Integer> currencyColumns) {
        String stamp = LocalDate.now().format(FILE_DATE);
        if (format == Format.PDF) {
            return new ExportFile(PdfExportUtil.generate(title, subtitle, filters, headers, rows, HEADER_COLOR, currencyColumns),
                    baseName + "-" + stamp + ".pdf", "application/pdf");
        }
        return new ExportFile(ExcelExportUtil.generate(title.length() > 31 ? title.substring(0, 31) : title, headers, rows,
                HEADER_COLOR, currencyColumns), baseName + "-" + stamp + ".xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    private static LocalDate[] period(LocalDate from, LocalDate to) {
        LocalDate start = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate end = to != null ? to : LocalDate.of(2999, 12, 31);
        if (start.isAfter(end)) throw new BadRequestException("La date de début doit précéder la date de fin");
        return new LocalDate[]{start, end};
    }

    private static String percent(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() == 0) return "—";
        return part.multiply(BigDecimal.valueOf(100)).divide(whole, 1, RoundingMode.HALF_UP).toPlainString() + " %";
    }

    private static String statusLabel(BudgetStatus status) {
        if (status == null) return "—";
        return switch (status) {
            case DRAFT -> "Brouillon";
            case ACTIVE -> "Actif";
            case CLOSED -> "Clôturé";
        };
    }
}
