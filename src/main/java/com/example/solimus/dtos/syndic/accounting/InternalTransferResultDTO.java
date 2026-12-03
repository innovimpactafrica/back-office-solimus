package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Virement interne : les deux écritures créées (sortie puis entrée). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InternalTransferResultDTO {
    private String transferRef;
    private BigDecimal amount;
    private TreasuryEntryDTO outgoing;
    private TreasuryEntryDTO incoming;
}
