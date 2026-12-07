package com.example.solimus.services.auth;

/**
 * Interface pour le service d'envoi d'emails
 */
public interface EmailService {

    /**
     * Envoie un code d'activation par email à un utilisateur
     *
     * @param email L'email du destinataire
     * @param code  Le code d'activation à 6 chiffres
     * @param firstName Le prénom de l'utilisateur
     */
    void sendActivationCode(String email, String code, String firstName);

    /**
     * Envoie un code de réinitialisation de mot de passe (mobile / prestataire, code à 4 chiffres).
     */
    void sendPasswordResetCode(String email, String code, String firstName);

    /**
     * Envoie un LIEN de réinitialisation de mot de passe (web : admin, syndic, copropriétaire, locataire).
     * Le lien contient le token UUID de réinitialisation et expire après 15 minutes.
     *
     * @param email     L'email du destinataire.
     * @param token     Le token UUID de réinitialisation.
     * @param firstName Le prénom de l'utilisateur (pour personnaliser l'email).
     */
    void sendPasswordResetLink(String email, String token, String firstName);

    // Profils web : code OTP (parcours en 3 étapes de l'API) + lien vers la page de réinitialisation
    // (reset-password.html?email=…&code=…) qui enchaîne elle-même la vérification du code
    void sendPasswordResetCodeAndLink(String email, String code, String firstName);

    /**
     * Envoie un email libre (sujet + corps texte).
     */
    void sendEmail(String to, String subject, String body);

    /**
     * Envoie un lien d'activation de compte à un utilisateur créé par l'admin.
     * Le lien contient un token UUID sécurisé et expire après 15 minutes.
     *
     * @param email     L'email de l'utilisateur destinataire.
     * @param token     Le token UUID d'activation.
     * @param firstName Le prénom de l'utilisateur (pour personnaliser l'email).
     */
    void sendUserActivationLink(String email, String token, String firstName);
    /**
     * Envoie une notification à un prestataire pour une nouvelle demande d'intervention.
     */
    void sendInterventionNotification(String email, String providerName, String title, String residenceName);

    /**
     * Envoie une notification au syndic pour une nouvelle demande de travaux sur partie commune créée par un copropriétaire.
     */
    void sendSyndicInterventionNotification(String email, String syndicName, String title, String residenceName, String ownerName);

    /**
     * Envoie une notification à un copropriétaire pour un signalement résolu par le syndic.
     */
    void sendSignalementResoluNotification(String email, String firstName, String signalementTitle, String noteCloture);

    /**
     * Envoie les identifiants (email + mot de passe temporaire) à un syndic créé par l'admin.
     * Précise qu'il peut changer ce mot de passe depuis "Mon profil" après sa première connexion.
     */
    void sendSyndicAccountCreated(String email, String temporaryPassword, String firstName, String companyName);

    /**
     * Envoie les identifiants (email + mot de passe temporaire) à un copropriétaire créé par le syndic.
     * Précise qu'il peut changer ce mot de passe depuis "Mon profil" après sa première connexion.
     */
    void sendCoOwnerAccountCreated(String email, String temporaryPassword, String firstName);

    /**
     * Envoie les identifiants (email + mot de passe temporaire) à un locataire créé par le syndic.
     * Précise qu'il peut changer ce mot de passe depuis "Mon profil" après sa première connexion.
     */
    void sendTenantAccountCreated(String email, String temporaryPassword, String firstName);
}
