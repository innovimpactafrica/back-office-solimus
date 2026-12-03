package com.example.solimus.enums;

public enum ProviderInvoiceStatus {
    A_PAYER("À payer"),
    PARTIELLEMENT_PAYEE("Partiellement payée"),
    PAYEE("Payée"),
    ANNULEE("Annulée");

    private final String label;

    ProviderInvoiceStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
