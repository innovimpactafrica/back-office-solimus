package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Journal d'un compte : solde actuel, totaux de la période filtrée et écritures paginées. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TreasuryEntryPageDTO {
    private Long accountId;
    private String accountName;
    private BigDecimal balance;
    private LocalDate from;
    private LocalDate to;
    private BigDecimal periodDebit;
    private BigDecimal periodCredit;
    private org.springframework.data.domain.Page<TreasuryEntryDTO> entries;
}
