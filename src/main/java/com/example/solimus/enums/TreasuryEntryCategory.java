package com.example.solimus.enums;

/**
 * Nature d'une écriture de trésorerie. Le sens est porté par les montants : DÉBIT = encaissement (entrée
 * d'argent sur le compte), CRÉDIT = décaissement (sortie), convention comptable d'un compte de trésorerie.
 */
public enum TreasuryEntryCategory {
    ENCAISSEMENT_CHARGES("Encaissement appel de charges", true),
    APPROVISIONNEMENT("Approvisionnement du compte", true),
    AUTRE_ENCAISSEMENT("Autre encaissement", true),
    DEPENSE("Dépense", false),
    PAIEMENT_FACTURE("Paiement facture prestataire", false),
    VIREMENT_INTERNE_SORTIE("Virement interne (sortie)", false),
    VIREMENT_INTERNE_ENTREE("Virement interne (entrée)", true);

    private final String label;
    private final boolean inflow;

    TreasuryEntryCategory(String label, boolean inflow) {
        this.label = label;
        this.inflow = inflow;
    }

    public String getLabel() {
        return label;
    }

    /** true : écriture au DÉBIT (entrée d'argent) ; false : au CRÉDIT (sortie). */
    public boolean isInflow() {
        return inflow;
    }
}
