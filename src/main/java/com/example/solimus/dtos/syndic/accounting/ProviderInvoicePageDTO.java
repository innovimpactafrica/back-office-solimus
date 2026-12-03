package com.example.solimus.dtos.syndic.accounting;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Factures prestataires paginées, avec le total restant à payer. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProviderInvoicePageDTO {
    private BigDecimal totalRemaining;
    private long unpaidCount;
    private org.springframework.data.domain.Page<ProviderInvoiceDTO> invoices;
}
