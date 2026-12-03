package com.example.solimus.security;

import com.example.solimus.entities.SyndicSubscription;
import com.example.solimus.entities.User;
import com.example.solimus.enums.SubscriptionStatus;
import com.example.solimus.enums.SyndicPlanFeature;
import com.example.solimus.repositories.SyndicSubscriptionRepository;
import com.example.solimus.repositories.UserRepository;
import com.example.solimus.services.shared.SubscriptionPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Vérifie si le syndic connecté a accès à une fonctionnalité précise, selon les fonctionnalités incluses
 * dans sa formule d'abonnement active. Utilisé depuis @PreAuthorize
 */
@Component("planFeatureGuard")
@RequiredArgsConstructor
public class PlanFeatureGuard {

    private final SyndicSubscriptionRepository syndicSubscriptionRepository;
    private final UserRepository userRepository;
    private final SubscriptionPolicy subscriptionPolicy;

    public boolean hasFeature(String featureName) {

        // Abonnements suspendus : toutes les fonctionnalités sont ouvertes à tout syndic
        if (!subscriptionPolicy.isSyndicEnabled()) {
            return true;
        }

        // Récupère le syndic actuellement authentifié
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User currentUser = userRepository.findByEmail(email).orElse(null);
        if (currentUser == null) {
            return false; // S'il n'existe pas on refuse directement
        }

        //Sinon
        //Transformer le String en Enum
        SyndicPlanFeature feature = SyndicPlanFeature.valueOf(featureName);

        // Vérifie que le syndic possède un abonnement actif incluant la fonctionnalité demandée.
        // On cherche directement le statut ACTIVE — jamais "le plus récent par date de fin", qui
        // peut ramener un abonnement annulé dont la date de fin est simplement plus lointaine
        // (ex: ancien abonnement annuel remplacé par un nouveau mensuel).
        return syndicSubscriptionRepository.findFirstBySyndicIdAndStatus(currentUser.getId(), SubscriptionStatus.ACTIVE)

                // Sécurité supplémentaire : le job d'expiration horaire n'a peut-être pas encore
                // basculé un abonnement dont la date de fin est déjà dépassée
                .filter(SyndicSubscription::isCurrentlyActive)

                // Si l'abonnement est actif, vérifie que son plan contient bien la fonctionnalité demandée (feature)
                .map(subscription ->
                        subscription.getSyndicPlan()
                                .getFeatures()
                                .contains(feature))

                // Si aucun abonnement n'a été trouvé ou si une étape précédente n'a pas abouti, retourne false (accès refusé)
                .orElse(false);    }
}
