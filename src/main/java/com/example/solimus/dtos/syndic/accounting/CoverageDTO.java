package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Solde de couverture = Trésorerie + Impayés appels de charges − Factures prestataires à payer. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoverageDTO {
    private Long residenceId;
    private BigDecimal treasury;
    private BigDecimal unpaidChargeCalls;
    private BigDecimal unpaidRegularCharges;
    private BigDecimal unpaidExceptionalCharges;
    private BigDecimal providerInvoicesToPay;
    private long unpaidInvoiceCount;
    private BigDecimal coverageBalance;
    private String formula;
    private List<TreasuryAccountDTO> accounts;
    private List<TreasuryCategoryDTO> balancesByCategory;
}
