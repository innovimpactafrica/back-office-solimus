package com.example.solimus.enums;

/** Nature d'un compte de trésorerie (wallet) du syndic. */
public enum TreasuryAccountType {
    BANQUE("Banque"),
    CAISSE("Caisse"),
    ORANGE_MONEY("Orange Money"),
    WAVE("Wave"),
    FREE_MONEY("Free Money"),
    AUTRE("Autre");

    private final String label;

    TreasuryAccountType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
