package com.example.solimus.services.shared;

import com.example.solimus.exceptions.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Abonnements, réglés séparément pour les syndics et pour les prestataires.
 * <ul>
 *   <li><b>Syndic</b> ({@code app.subscriptions.syndic.enabled}, actif par défaut) : formule obligatoire, payée
 *       via TouchPay / GU (Wave, Orange Money). Fonctionnalités et limites selon la formule
 *       ({@code PlanFeatureGuard}, {@code PlanLimitGuard}) ; création d'un syndic par l'admin avec formule,
 *       durée et paiement.</li>
 *   <li><b>Prestataire</b> : plus d'abonnement (supprimé définitivement, sans réglage). Aucun blocage des
 *       routes {@code /api/provider/**} ; un prestataire reçoit les demandes de sa spécialité, l'accès dépendant
 *       uniquement du solde du wallet.</li>
 * </ul>
 * Désactivé, un type d'abonnement ne bloque plus rien et ses endpoints de paiement renvoient 400 ; les
 * données d'abonnement existantes ne sont jamais modifiées.
 */
@Component
public class SubscriptionPolicy {

    private final boolean syndicEnabled;
    public SubscriptionPolicy(@Value("${app.subscriptions.syndic.enabled:true}") boolean syndicEnabled) {
        this.syndicEnabled = syndicEnabled;
    }

    public boolean isSyndicEnabled() {
        return syndicEnabled;
    }

    /** Abonnements prestataire supprimés : toujours false (plus aucun blocage ni paiement d'abonnement). */
    public boolean isProviderEnabled() {
        return false;
    }

    /** Endpoints de souscription / renouvellement / changement de formule du syndic. */
    public void assertSyndicEnabled() {
        if (!syndicEnabled) {
            throw new BadRequestException("Les abonnements syndic sont suspendus : aucun paiement d'abonnement n'est nécessaire.");
        }
    }

    /** Endpoints de souscription / renouvellement du prestataire. */
    public void assertProviderEnabled() {
        if (!isProviderEnabled()) {
            throw new BadRequestException("Il n'y a plus d'abonnement prestataire : vous recevez les demandes de votre "
                    + "spécialité, l'accès dépend uniquement du solde de votre wallet.");
        }
    }
}
