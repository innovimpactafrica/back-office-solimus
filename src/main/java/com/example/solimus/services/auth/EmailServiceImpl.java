package com.example.solimus.services.auth;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Service d'envoi d'emails pour Solimus.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@org.springframework.scheduling.annotation.Async(com.example.solimus.config.AsyncConfig.MAIL_EXECUTOR)
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;

    // =========================================================================
    // CONFIGURATION EMAIL
    // =========================================================================

    @Value("${mail.from:admincoopachat@yopmail.com}")
    private String mailFrom;

    @Value("${mail.app.name:Solimus}")
    private String appName;

    @Value("${app.frontend.activation-url:https://api.solimus.sn/reset-password.html?mode=activation&token=}")
    private String activationUrl;

    // URL de base de la page web de réinitialisation (le token est concaténé derrière).
    // Configureable via la propriété sans impacter le code : app.frontend.reset-password-url
    @Value("${app.frontend.reset-password-url:https://api.solimus.sn/reset-password.html?token=}")
    private String resetPasswordUrl;


    // =========================================================================
    // ENVOI AVEC NOUVELLES TENTATIVES
    // =========================================================================
    private static final int MAX_SEND_ATTEMPTS = 3;

    // Le serveur SMTP (OVH) refuse parfois ponctuellement une connexion ou une authentification
    // ("Authentication failed", timeout TLS) alors que les identifiants sont bons : on réessaie
    // 2 fois (après 5 s puis 10 s). Exécuté sur le pool "mail-" (@Async), sans bloquer de requête HTTP.
    private void sendWithRetry(MimeMessage message) {
        org.springframework.mail.MailException last = null;
        for (int attempt = 1; attempt <= MAX_SEND_ATTEMPTS; attempt++) {
            try {
                mailSender.send(message);
                if (attempt > 1) log.info("Email envoyé à la tentative {}/{}", attempt, MAX_SEND_ATTEMPTS);
                return;
            } catch (org.springframework.mail.MailException e) {
                last = e;
                if (attempt < MAX_SEND_ATTEMPTS) {
                    log.warn("Échec d'envoi email (tentative {}/{}) : {} — nouvel essai dans {} s",
                            attempt, MAX_SEND_ATTEMPTS, e.getMessage(), attempt * 5);
                    try {
                        Thread.sleep(attempt * 5000L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw e;
                    }
                }
            }
        }
        throw last;
    }

    // =========================================================================
    // EMAIL GÉNÉRIQUE
    // =========================================================================
    @Override
    public void sendEmail(String to, String subject, String body) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(mailFrom);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(body != null ? body : "", false);
            sendWithRetry(message);
            log.info("Email envoyé à: {} (sujet: {})", to, subject);
        } catch (Exception e) {
            log.error("Erreur envoi email à {}: {}", to, e.getMessage());
        }
    }

    // =========================================================================
    // ACTIVATION ET INSCRIPTION
    // =========================================================================
    @Override
    public void sendActivationCode(String email, String code, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Code de vérification - " + appName);

            String body = String.format(
                "Bonjour %s,%n%nVotre code de vérification %s est : %s%n%nCe code expire dans 15 minutes.%n%nSi vous n'êtes pas à l'origine de cette demande, ignorez cet email.%n%nL'équipe %s",
                firstName != null ? firstName : "", appName, code, appName
            );

            // Même présentation que les autres emails (texte + HTML) : le code est mis en évidence
            String safeName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp = HtmlUtils.htmlEscape(appName);
            String safeCode = HtmlUtils.htmlEscape(code);
            String htmlBody = "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                    "<p>Bonjour <strong>" + safeName + "</strong>,</p>" +
                    "<p>Votre code de vérification <strong>" + safeApp + "</strong> est :</p>" +
                    "<p style=\"font-size:30px;font-weight:700;letter-spacing:8px;margin:18px 0;color:#1a56db;\">" + safeCode + "</p>" +
                    "<p>Ce code expire dans <strong>15 minutes</strong>.</p>" +
                    "<p style=\"font-size:13px;color:#666;\">Si vous n'êtes pas à l'origine de cette demande, ignorez cet email.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + safeApp + "</strong></p>" +
                    "</body></html>";

            helper.setText(body, htmlBody);
            sendWithRetry(message);

            log.info("Code d'activation envoyé avec succès à: {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi du code d'activation à {}: {}", email, e.getMessage());
        }
    }

    @Override
    public void sendUserActivationLink(String email, String token, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Activez votre compte - " + appName);

            String activationLink = activationUrl + token;

            String textBody = String.format(
                    "Bonjour %s,%n%n" +
                            "L'administrateur %s vous a créé un compte utilisateur.%n%n" +
                            "Pour activer votre compte et définir votre mot de passe, cliquez sur ce lien :%n" +
                            "%s%n%n" +
                            "Ce lien expire dans 15 minutes.%n%n" +
                            "Si vous n'êtes pas concerné(e), ignorez cet email.%n%n" +
                            "L'équipe %s",
                    firstName != null ? firstName : "", appName, activationLink, appName
            );

            String safeName = org.springframework.web.util.HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp  = org.springframework.web.util.HtmlUtils.htmlEscape(appName);
            String safeLink = org.springframework.web.util.HtmlUtils.htmlEscape(activationLink);

            String htmlBody = String.format(
                    "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                            "<p>Bonjour <strong>%s</strong>,</p>" +
                            "<p>L'administrateur de la plateforme <strong>%s</strong> vous a créé un compte.</p>" +
                            "<p>Votre identifiant de connexion : <strong>%s</strong></p>" +
                            "<p>Pour activer votre compte et définir votre mot de passe, cliquez sur le bouton ci-dessous :</p>" +
                            "<p style=\"margin:28px 0;\">" +
                            "  <a href=\"%s\" style=\"display:inline-block;padding:13px 28px;background-color:#1a56db;" +
                            "     color:#ffffff;text-decoration:none;border-radius:8px;font-weight:700;font-size:15px;\">" +
                            "    Activer mon compte" +
                            "  </a>" +
                            "</p>" +
                            "<p style=\"font-size:13px;color:#666;\">Si le bouton ne fonctionne pas, copiez cette adresse dans votre navigateur :</p>" +
                            "<p style=\"word-break:break-all;font-size:12px;color:#444;\">%s</p>" +
                            "<p style=\"margin-top:20px;\">Ce lien est valable <strong>15 minutes</strong> à partir de sa réception.</p>" +
                            "<p>Si vous n'êtes pas concerné(e) par ce message, ignorez cet email.</p>" +
                            "<p>Cordialement,<br>L'équipe <strong>%s</strong></p>" +
                            "</body></html>",
                    safeName,
                    safeApp,
                    HtmlUtils.htmlEscape(email),
                    safeLink,
                    safeLink,
                    safeApp
            );

            helper.setText(textBody, htmlBody);
            sendWithRetry(message);
            log.info("Lien d'activation utilisateur envoyé avec succès à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi du lien d'activation utilisateur à {} : {}", email, e.getMessage(), e);
        }
    }

    // =========================================================================
    // MOT DE PASSE
    // =========================================================================
    @Override
    public void sendPasswordResetCode(String email, String code, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Réinitialisation de mot de passe - " + appName);

            String body = String.format(
                "Bonjour %s,%n%nVous avez demandé la réinitialisation de votre mot de passe pour %s.%n%nVotre code de réinitialisation est : %s%n%nCe code expire dans 15 minutes.%n%nSi vous n'êtes pas à l'origine de cette demande, ignorez cet email.%n%nL'équipe %s",
                firstName != null ? firstName : "", appName, code, appName
            );
            
            helper.setText(body, false);
            sendWithRetry(message);

            log.info("Code de réinitialisation envoyé avec succès à: {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi du code de réinitialisation à {}: {}", email, e.getMessage());
        }
    }

    // =========================================================================
    // RÉINITIALISATION — LIEN WEB (admin, syndic, copropriétaire, locataire)
    // =========================================================================
    @Override
    public void sendPasswordResetCodeAndLink(String email, String code, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Code de réinitialisation de mot de passe - " + appName);

            // Page de réinitialisation (URL configurée sans son "?token=") + email + code
            String page = resetPasswordUrl.contains("?") ? resetPasswordUrl.substring(0, resetPasswordUrl.indexOf('?')) : resetPasswordUrl;
            String resetLink = page + "?email=" + java.net.URLEncoder.encode(email, java.nio.charset.StandardCharsets.UTF_8)
                    + "&code=" + java.net.URLEncoder.encode(code, java.nio.charset.StandardCharsets.UTF_8);
            String safeName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp = HtmlUtils.htmlEscape(appName);
            String safeCode = HtmlUtils.htmlEscape(code);
            String safeLink = HtmlUtils.htmlEscape(resetLink);

            String textBody = String.format(
                    "Bonjour %s,%n%n" +
                            "Vous avez demandé la réinitialisation de votre mot de passe pour %s.%n%n" +
                            "Votre code de réinitialisation : %s%n%n" +
                            "Vous pouvez aussi ouvrir ce lien :%n%s%n%n" +
                            "Le code et le lien expirent dans 15 minutes.%n%n" +
                            "Si vous n'êtes pas à l'origine de cette demande, ignorez cet email.%n%n" +
                            "L'équipe %s",
                    safeName, appName, code, resetLink, appName);

            String htmlBody = String.format(
                    "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                            "<p>Bonjour <strong>%s</strong>,</p>" +
                            "<p>Vous avez demandé la réinitialisation de votre mot de passe pour <strong>%s</strong>.</p>" +
                            "<p>Votre code de réinitialisation :</p>" +
                            "<p style=\"font-size:30px;font-weight:700;letter-spacing:8px;margin:18px 0;color:#1a56db;\">%s</p>" +
                            "<p>Ou cliquez sur le bouton ci-dessous :</p>" +
                            "<p style=\"margin:22px 0;\">" +
                            "  <a href=\"%s\" style=\"display:inline-block;padding:13px 28px;background-color:#1a56db;" +
                            "     color:#ffffff;text-decoration:none;border-radius:8px;font-weight:700;font-size:15px;\">" +
                            "    Réinitialiser mon mot de passe" +
                            "  </a>" +
                            "</p>" +
                            "<p style=\"font-size:13px;color:#666;\">Si le bouton ne fonctionne pas, copiez cette adresse dans votre navigateur :</p>" +
                            "<p style=\"word-break:break-all;font-size:12px;color:#444;\">%s</p>" +
                            "<p style=\"margin-top:20px;\">Le code et le lien sont valables <strong>15 minutes</strong>.</p>" +
                            "<p>Si vous n'êtes pas concerné(e) par ce message, ignorez cet email.</p>" +
                            "<p>Cordialement,<br>L'équipe <strong>%s</strong></p>" +
                            "</body></html>",
                    safeName, safeApp, safeCode, safeLink, safeLink, safeApp);

            helper.setText(textBody, htmlBody);
            sendWithRetry(message);
            log.info("Code et lien de réinitialisation envoyés à : {}", email);
        } catch (Exception e) {
            log.error("Erreur lors de l'envoi du code de réinitialisation à {} : {}", email, e.getMessage(), e);
        }
    }

    @Override
    public void sendPasswordResetLink(String email, String token, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Réinitialisation de mot de passe - " + appName);

            String resetLink = resetPasswordUrl + token;

            String safeName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp = HtmlUtils.htmlEscape(appName);
            String safeLink = HtmlUtils.htmlEscape(resetLink);

            String textBody = String.format(
                    "Bonjour %s,%n%n" +
                            "Vous avez demandé la réinitialisation de votre mot de passe pour %s.%n%n" +
                            "Pour choisir un nouveau mot de passe, ouvrez ce lien :%n%s%n%n" +
                            "Ce lien expire dans 15 minutes.%n%n" +
                            "Si vous n'êtes pas à l'origine de cette demande, ignorez cet email.%n%n" +
                            "L'équipe %s",
                    safeName, appName, resetLink, appName);

            String htmlBody = String.format(
                    "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                            "<p>Bonjour <strong>%s</strong>,</p>" +
                            "<p>Vous avez demandé la réinitialisation de votre mot de passe pour <strong>%s</strong>.</p>" +
                            "<p style=\"margin:28px 0;\">" +
                            "  <a href=\"%s\" style=\"display:inline-block;padding:13px 28px;background-color:#1a56db;" +
                            "     color:#ffffff;text-decoration:none;border-radius:8px;font-weight:700;font-size:15px;\">" +
                            "    Réinitialiser mon mot de passe" +
                            "  </a>" +
                            "</p>" +
                            "<p style=\"font-size:13px;color:#666;\">Si le bouton ne fonctionne pas, copiez cette adresse dans votre navigateur :</p>" +
                            "<p style=\"word-break:break-all;font-size:12px;color:#444;\">%s</p>" +
                            "<p style=\"margin-top:20px;\">Ce lien est valable <strong>15 minutes</strong> à partir de sa réception.</p>" +
                            "<p>Si vous n'êtes pas concerné(e) par ce message, ignorez cet email.</p>" +
                            "<p>Cordialement,<br>L'équipe <strong>%s</strong></p>" +
                            "</body></html>",
                    safeName, safeApp, safeLink, safeLink, safeApp);

            helper.setText(textBody, htmlBody);
            sendWithRetry(message);
            log.info("Lien de réinitialisation envoyé avec succès à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi du lien de réinitialisation à {} : {}", email, e.getMessage(), e);
        }
    }

    // =========================================================================
    // INTERVENTIONS
    // =========================================================================

    @Override
    public void sendInterventionNotification(String email, String providerName, String title, String residenceName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Nouvelle opportunité d'intervention - " + appName);

            String htmlBody = "<html><body style=\"font-family:sans-serif;line-height:1.6;color:#333;\">" +
                    "<div style=\"max-width:600px;margin:auto;border:1px solid #eee;padding:20px;border-radius:10px;\">" +
                    "<h2 style=\"color:#1a56db;\">Bonjour " + providerName + ",</h2>" +
                    "<p>Une nouvelle demande d'intervention vient d'être publiée dans votre secteur.</p>" +
                    "<div style=\"background-color:#f9f9f9;padding:15px;border-left:4px solid #1a56db;margin:20px 0;\">" +
                    "<strong>Titre :</strong> " + title + "<br>" +
                    "<strong>Résidence :</strong> " + residenceName +
                    "</div>" +
                    "<p>Connectez-vous à votre application mobile pour consulter les détails et envoyer votre devis.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + appName + "</strong></p>" +
                    "</div></body></html>";

            helper.setText(htmlBody, true);
            sendWithRetry(message);
            log.info("Notification d'intervention envoyée à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi de la notification d'intervention à {} : {}", email, e.getMessage());
        }
    }

    @Override
    public void sendSyndicInterventionNotification(String email, String syndicName, String title, String residenceName, String ownerName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Nouvelle demande de travaux - Partie commune - " + appName);

            String htmlBody = "<html><body style=\"font-family:sans-serif;line-height:1.6;color:#333;\">" +
                    "<div style=\"max-width:600px;margin:auto;border:1px solid #eee;padding:20px;border-radius:10px;\">" +
                    "<h2 style=\"color:#1a56db;\">Bonjour " + syndicName + ",</h2>" +
                    "<p>Un copropriétaire de la résidence <strong>" + residenceName + "</strong> a signalé un problème sur une partie commune.</p>" +
                    "<div style=\"background-color:#f9f9f9;padding:15px;border-left:4px solid #1a56db;margin:20px 0;\">" +
                    "<strong>Signalé par :</strong> " + ownerName + "<br>" +
                    "<strong>Titre :</strong> " + title + "<br>" +
                    "<strong>Résidence :</strong> " + residenceName +
                    "</div>" +
                    "<p>Connectez-vous à votre espace syndic pour consulter les détails et prendre en charge cette demande.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + appName + "</strong></p>" +
                    "</div></body></html>";

            helper.setText(htmlBody, true);
            sendWithRetry(message);
            log.info("Notification de travaux partie commune envoyée au syndic : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi de la notification au syndic {} : {}", email, e.getMessage());
        }
    }

    @Override
    public void sendSignalementResoluNotification(String email, String firstName, String signalementTitle, String noteCloture) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Signalement résolu - " + appName);

            String safeFirstName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeTitle = HtmlUtils.htmlEscape(signalementTitle != null ? signalementTitle : "");
            String safeNote = HtmlUtils.htmlEscape(noteCloture != null ? noteCloture : "");
            String safeApp = HtmlUtils.htmlEscape(appName);

            String htmlBody = "<html><body style=\"font-family:sans-serif;line-height:1.6;color:#333;\">" +
                    "<div style=\"max-width:600px;margin:auto;border:1px solid #eee;padding:20px;border-radius:10px;\">" +
                    "<h2 style=\"color:#1a56db;\">Bonjour " + safeFirstName + ",</h2>" +
                    "<p>Votre signalement a été traité par le syndic.</p>" +
                    "<div style=\"background-color:#f9f9f9;padding:15px;border-left:4px solid #1a56db;margin:20px 0;\">" +
                    "<strong>Titre :</strong> " + safeTitle + "<br>";

            if (noteCloture != null && !noteCloture.trim().isEmpty()) {
                htmlBody += "<strong>Note de clôture :</strong> " + safeNote + "<br>";
            }

            htmlBody += "</div>" +
                    "<p>Connectez-vous à votre application pour consulter les détails.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + safeApp + "</strong></p>" +
                    "</div></body></html>";

            helper.setText(htmlBody, true);
            sendWithRetry(message);
            log.info("Notification de signalement résolu envoyée à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi de la notification de signalement résolu à {} : {}", email, e.getMessage());
        }
    }

    // =========================================================================
    // SYNDIC — CRÉATION DE COMPTE PAR L'ADMIN
    // =========================================================================
    @Override
    public void sendSyndicAccountCreated(String email, String temporaryPassword, String firstName, String companyName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Votre accès " + appName + " — " + companyName);

            String safeName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp = HtmlUtils.htmlEscape(appName);
            String safeEmail = HtmlUtils.htmlEscape(email);
            String safePassword = HtmlUtils.htmlEscape(temporaryPassword);

            String textBody = String.format(
                    "Bonjour %s,%n%n" +
                            "Un compte syndic vient d'être créé pour vous sur %s.%n%n" +
                            "Identifiant de connexion : %s%n" +
                            "Mot de passe temporaire : %s%n%n" +
                            "Après votre première connexion, vous pouvez modifier ce mot de passe depuis le module \"Mon profil\".%n%n" +
                            "Cordialement,%nL'équipe %s",
                    firstName != null ? firstName : "", appName, email, temporaryPassword, appName
            );

            String htmlBody = "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                    "<p>Bonjour <strong>" + safeName + "</strong>,</p>" +
                    "<p>Un compte syndic vient d'être créé pour vous sur <strong>" + safeApp + "</strong>.</p>" +
                    "<div style=\"background-color:#f9f9f9;padding:15px;border-left:4px solid #1a56db;margin:20px 0;\">" +
                    "<strong>Identifiant :</strong> " + safeEmail + "<br>" +
                    "<strong>Mot de passe temporaire :</strong> <code style=\"font-size:16px;\">" + safePassword + "</code>" +
                    "</div>" +
                    "<p>Après votre première connexion, vous pouvez modifier ce mot de passe depuis le module <strong>\"Mon profil\"</strong>.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + safeApp + "</strong></p>" +
                    "</body></html>";

            helper.setText(textBody, htmlBody);
            sendWithRetry(message);
            log.info("Identifiants syndic envoyés avec succès à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi des identifiants syndic à {} : {}", email, e.getMessage(), e);
        }
    }

    @Override
    public void sendCoOwnerAccountCreated(String email, String temporaryPassword, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Votre accès " + appName);

            String safeName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp = HtmlUtils.htmlEscape(appName);
            String safeEmail = HtmlUtils.htmlEscape(email);
            String safePassword = HtmlUtils.htmlEscape(temporaryPassword);

            String textBody = String.format(
                    "Bonjour %s,%n%n" +
                            "Un compte copropriétaire vient d'être créé pour vous sur %s.%n%n" +
                            "Identifiant de connexion : %s%n" +
                            "Mot de passe temporaire : %s%n%n" +
                            "Après votre première connexion, vous pouvez modifier ce mot de passe depuis le module \"Mon profil\".%n%n" +
                            "Cordialement,%nL'équipe %s",
                    firstName != null ? firstName : "", appName, email, temporaryPassword, appName
            );

            String htmlBody = "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                    "<p>Bonjour <strong>" + safeName + "</strong>,</p>" +
                    "<p>Un compte copropriétaire vient d'être créé pour vous sur <strong>" + safeApp + "</strong>.</p>" +
                    "<div style=\"background-color:#f9f9f9;padding:15px;border-left:4px solid #1a56db;margin:20px 0;\">" +
                    "<strong>Identifiant :</strong> " + safeEmail + "<br>" +
                    "<strong>Mot de passe temporaire :</strong> <code style=\"font-size:16px;\">" + safePassword + "</code>" +
                    "</div>" +
                    "<p>Après votre première connexion, vous pouvez modifier ce mot de passe depuis le module <strong>\"Mon profil\"</strong>.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + safeApp + "</strong></p>" +
                    "</body></html>";

            helper.setText(textBody, htmlBody);
            sendWithRetry(message);
            log.info("Identifiants copropriétaire envoyés avec succès à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi des identifiants copropriétaire à {} : {}", email, e.getMessage(), e);
        }
    }

    @Override
    public void sendTenantAccountCreated(String email, String temporaryPassword, String firstName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(mailFrom);
            helper.setTo(email);
            helper.setSubject("Votre accès " + appName);

            String safeName = HtmlUtils.htmlEscape(firstName != null ? firstName : "");
            String safeApp = HtmlUtils.htmlEscape(appName);
            String safeEmail = HtmlUtils.htmlEscape(email);
            String safePassword = HtmlUtils.htmlEscape(temporaryPassword);

            String textBody = String.format(
                    "Bonjour %s,%n%n" +
                            "Un compte locataire vient d'être créé pour vous sur %s.%n%n" +
                            "Identifiant de connexion : %s%n" +
                            "Mot de passe temporaire : %s%n%n" +
                            "Après votre première connexion, vous pouvez modifier ce mot de passe depuis le module \"Mon profil\".%n%n" +
                            "Cordialement,%nL'équipe %s",
                    firstName != null ? firstName : "", appName, email, temporaryPassword, appName
            );

            String htmlBody = "<html><body style=\"font-family:sans-serif;font-size:15px;line-height:1.6;color:#333;\">" +
                    "<p>Bonjour <strong>" + safeName + "</strong>,</p>" +
                    "<p>Un compte locataire vient d'être créé pour vous sur <strong>" + safeApp + "</strong>.</p>" +
                    "<div style=\"background-color:#f9f9f9;padding:15px;border-left:4px solid #1a56db;margin:20px 0;\">" +
                    "<strong>Identifiant :</strong> " + safeEmail + "<br>" +
                    "<strong>Mot de passe temporaire :</strong> <code style=\"font-size:16px;\">" + safePassword + "</code>" +
                    "</div>" +
                    "<p>Après votre première connexion, vous pouvez modifier ce mot de passe depuis le module <strong>\"Mon profil\"</strong>.</p>" +
                    "<p>Cordialement,<br>L'équipe <strong>" + safeApp + "</strong></p>" +
                    "</body></html>";

            helper.setText(textBody, htmlBody);
            sendWithRetry(message);
            log.info("Identifiants locataire envoyés avec succès à : {}", email);

        } catch (Exception e) {
            log.error("Erreur lors de l'envoi des identifiants locataire à {} : {}", email, e.getMessage(), e);
        }
    }
}
