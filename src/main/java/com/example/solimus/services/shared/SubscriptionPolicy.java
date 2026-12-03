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
 *   <li><b>Prestataire</b> ({@code app.subscriptions.provider.enabled}, suspendu par défaut) : aucun blocage des
 *       routes {@code /api/provider/**}, aucune condition d'abonnement pour recevoir les demandes ; l'accès aux
 *       demandes dépend du solde du wallet.</li>
 * </ul>
 * Désactivé, un type d'abonnement ne bloque plus rien et ses endpoints de paiement renvoient 400 ; les
 * données d'abonnement existantes ne sont jamais modifiées.
 */
@Component
public class SubscriptionPolicy {

    private final boolean syndicEnabled;
    private final boolean providerEnabled;

    public SubscriptionPolicy(@Value("${app.subscriptions.syndic.enabled:true}") boolean syndicEnabled,
                              @Value("${app.subscriptions.provider.enabled:false}") boolean providerEnabled) {
        this.syndicEnabled = syndicEnabled;
        this.providerEnabled = providerEnabled;
    }

    public boolean isSyndicEnabled() {
        return syndicEnabled;
    }

    public boolean isProviderEnabled() {
        return providerEnabled;
    }

    /** Endpoints de souscription / renouvellement / changement de formule du syndic. */
    public void assertSyndicEnabled() {
        if (!syndicEnabled) {
            throw new BadRequestException("Les abonnements syndic sont suspendus : aucun paiement d'abonnement n'est nécessaire.");
        }
    }

    /** Endpoints de souscription / renouvellement du prestataire. */
    public void assertProviderEnabled() {
        if (!providerEnabled) {
            throw new BadRequestException("Les abonnements prestataire sont suspendus : l'accès aux demandes dépend "
                    + "du solde de votre wallet, aucun paiement d'abonnement n'est nécessaire.");
        }
    }
}
