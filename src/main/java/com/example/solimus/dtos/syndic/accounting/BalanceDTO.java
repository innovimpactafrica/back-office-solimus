package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Balance (copropriétaires ou prestataires) avec les totaux. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BalanceDTO {
    private String title;
    private LocalDate editedOn;
    private Long residenceId;
    private List<BalanceRowDTO> rows;
    private BigDecimal totalMovementsDebit;
    private BigDecimal totalMovementsCredit;
    private BigDecimal totalBalanceDebit;
    private BigDecimal totalBalanceCredit;
}
