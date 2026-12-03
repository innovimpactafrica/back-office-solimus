package com.example.solimus.services.syndic.charge;

import com.example.solimus.dtos.syndic.charge.*;
import com.example.solimus.dtos.syndic.finance.FinanceDashboardDTO;
import com.example.solimus.dtos.syndic.finance.RecentPaymentDTO;
import com.example.solimus.enums.RepartitionMode;
import org.springframework.web.multipart.MultipartFile;

import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.util.List;

public interface ChargeService {

    //--------------------------------------------------
    // ===== BUDGET PRÉVISIONNEL =====
    //--------------------------------------------------

    /**
     * Étape 1— aperçu d'une résidence avant création du budget.
     * Retourne la liste des copropriétaires avec leurs tantièmes,
     * pour validation visuelle avant de passer à l'étape 2.
     */
    BudgetResidencePreviewDTO getResidencePreview(Long residenceId);

    /**
     * Étape 2 — aperçu de la répartition annuelle/par période AVANT la création du budget, à
     * partir des postes en cours de saisie. Aucune donnée enregistrée — calcul à la volée avec
     * exactement la même méthode que la création réelle (ChargeAllocationUtil.distributeByLargestRemainder).
     */
    BudgetRepartitionPreviewDTO previewBudgetRepartition(Long residenceId, BudgetRepartitionPreviewRequestDTO dto);

    /**
     * Crée un budget prévisionnel (résidence + année + postes budgétaires)
     * et retourne le détail complet avec la répartition calculée
     * par copropriétaire. Un seul budget actif par résidence/année.
     */
    BudgetDetailDTO createBudget(CreateBudgetDTO dto);


    /**
     * Recherche d'équipements communs pour autocomplétion des postes budgétaires
     */
    Page<CommonFacilitySuggestionDTO> searchCommonFacilities(Long residenceId, String q, Integer page, Integer size);

    /**
     * Enregistre une dépense libre sur un poste budgétaire (formulaire "Enregistrer une dépense")
     */
    CreateBudgetExpenseResultDTO createExpense(CreateBudgetExpenseDTO dto, MultipartFile justificatif);

    /**
     * Supprime une dépense enregistrée par erreur (annulation). Une trace de l'annulation
     * reste visible dans l'historique du budget — l'entrée d'origine n'est pas effacée.
     */
    void deleteExpense(Long transactionId);

    /**
     * Retourne le budget en cours (ACTIVE) pour une résidence
     */
    CurrentBudgetDTO getCurrentBudget(Long residenceId);

    /**
     * Aperçu avant génération d'un appel de charges pour une résidence
     * Utilise le budget actif de la résidence
     */
    ChargeCallPreviewDTO previewChargeCallByResidence(Long residenceId, Integer periodNumber);

    /**
     * Aperçu de la répartition d'un appel de charges exceptionnel AVANT sa création — écran
     * "Nouvel Appel Exceptionnel". Aucune donnée enregistrée — calcul à la volée avec exactement
     * la même méthode que la création réelle (ChargeAllocationUtil.distributeByLargestRemainder).
     */
    ExceptionalCallPreviewDTO previewExceptionalCall(Long residenceId, BigDecimal totalAmount, RepartitionMode repartitionMode);

    /**
     * Retourne la liste paginée des résidences du syndic connecté qui ont un budget actif
     */
    Page<ResidenceBudgetSummaryDTO> getResidencesWithActiveBudget(int page, int size);

    /**
     * Retourne la liste paginée des budgets du syndic + totaux globaux (nb budgets, nb actifs),
     * avec filtres résidence et année tous les deux optionnels
     */
    BudgetListResponse getBudgetsForSyndic(Long residenceId, Integer year, int page, int size);

    /**
     * Consulte le détail d'un budget existant — même structure
     * que createBudget, réutilisée pour l'affichage après coup.
     */
    BudgetDetailDTO getBudgetDetail(Long budgetId);

    /** Retourne le détail complet d'un budget pour la vue "carte KPI" : budget total, dépenses réelles
     globales, écart, consommation, et le tableau des postes (montantReel = montantPrevu en V1)*/
    BudgetOverviewDTO getBudgetOverview(Long budgetId);

    /**
     * Répartition du budget entre copropriétaires (onglet 2)
     * Retourne la quote-part de chaque copropriétaire sur ce budget, calculée via son tantième
     */
    Page<BudgetRepartitionItemDTO> getBudgetRepartition(Long budgetId, Integer page, Integer size);

    /**
     * Liste des appels de charges liés à un budget (onglet 3)
     * Retourne tous les appels de charges générés pour ce budget avec leur statut calculé à la volée
     */
    Page<BudgetLinkedChargeCallDTO> getBudgetLinkedChargeCalls(Long budgetId, Integer page, Integer size);

    /**
     * Retourne l'historique des événements d'un budget (création, clôture... onglet 4)
     */
    Page<HistoryItemDTO> getBudgetHistory(Long budgetId, Integer page, Integer size);

    /**
     * Clôturer un budget
     * Change le statut du budget à CLOSED et trace l'action dans le journal d'activité
     */
    void closeBudget(Long budgetId);

    /**
     * Réactiver un budget clôturé
     * Change le statut du budget de CLOSED à ACTIVE et trace l'action dans le journal d'activité.
     * Utile quand le budget a déjà des appels de charges générés (donc non supprimable).
     */
    void reopenBudget(Long budgetId);

    /**
     * Supprimer un budget prévisionnel
     * Supprime le budget et tous ses postes budgétaires associés (y compris s'il est clôturé,
     * tant qu'aucun appel de charges n'a été généré)
     */
    void deleteBudget(Long budgetId);

  
    //--------------------------------------------------
    // ===== APPEL DE CHARGES =====
    //--------------------------------------------------

    /**
     * Génère un appel de charges et envoie les emails aux copropriétaires.
     * Utilise le budget actif de la résidence.
     */
    void generateChargeCall(Long residenceId, GenerateChargeCallDTO dto);

    
    /**
     * Lister les appels de charges du syndic, pour une année donnée (année en cours par défaut si
     * non fournie), avec filtre résidence optionnel — residenceId null = toutes résidences (vue
     * globale module Charges), fourni = une résidence précise (bouton "Voir plus" depuis une fiche résidence)
     */
    ChargeCallListResponse getChargeCallsForSyndic(Long residenceId, Integer year, int page, int size);

    /**
     * Retourne le reçu de paiement d'une ligne de charge (dernier paiement COMPLETED)
     */
    ChargeCallReceiptDTO getChargeCallReceipt(Long chargeCallItemId);

    /**
     * Détail d'un appel de charges
     * Retourne le détail complet d'un appel de charges avec les KPIs et le suivi par copropriétaire
     */
    ChargeCallDetailDTO getChargeCallDetail(Long chargeCallId);

    /**
     * Rappeler un appel de charges
     * Renvoie un email de rappel aux copropriétaires qui n'ont pas encore payé
     * Retourne le nombre de rappels envoyés
     */
    int remindChargeCall(Long chargeCallId);

    /**
     * Supprimer un appel de charges
     * Supprime l'appel de charges et tous ses items. Seul possible si aucun paiement n'a été effectué.
     */
    void deleteChargeCall(Long chargeCallId);

    /**
     * Supprimer un appel exceptionnel
     * Supprime l'appel exceptionnel et tous ses items. Seul possible si aucun paiement n'a été effectué.
     */
    void deleteExceptionalCall(Long exceptionalCallId);

    //--------------------------------------------------
    // ===== APPEL DE CHARGES EXCEPTIONNEL =====
    //--------------------------------------------------

    /**
     * Créer un Appel Exceptionnel — Section 1 (Informations générales)
     * Crée l'entité en statut BROUILLON, complétée par les sections suivantes
     */
    ExceptionalCallDetailDTO createExceptionalCall(CreateExceptionalCallDTO dto);

    /**
     * Mettre à jour les informations financières d'un appel exceptionnel
     */
    ExceptionalCallDetailDTO updateExceptionalCallFinancialInfo(Long exceptionalCallId, UpdateExceptionalCallFinancialDTO dto);

    /**
     * Activer un appel exceptionnel et envoyer les emails aux copropriétaires
     */
    ExceptionalCallDetailDTO activateExceptionalCall(Long exceptionalCallId, Boolean sendEmails, List<MultipartFile> documents);


    /**
     * Lister les appels exceptionnels du syndic
     * Retourne la liste paginée des appels exceptionnels du syndic connecté, avec filtres
     * résidence et année tous les deux optionnels
     */
    ExceptionalCallListResponse getExceptionalCallsForSyndic(Long residenceId, Integer year, int page, int size);

    /**
     * Vue d'ensemble d'un appel exceptionnel (onglet 1)
     * Retourne les KPIs et informations générales
     */
    ExceptionalCallOverviewDTO getExceptionalCallOverview(Long exceptionalCallId);

    /**
     * Répartition d'un appel exceptionnel entre copropriétaires (onglet 2)
     */
    Page<ExceptionalCallItemDetailDTO> getExceptionalCallRepartition(Long exceptionalCallId, int page, int size);

    /**
     * Paiements reçus pour un appel exceptionnel (onglet 3)
     */
    Page<ExceptionalCallPaymentDTO> getExceptionalCallPayments(Long exceptionalCallId, int page, int size);

    /**
     * Documents rattachés à un appel exceptionnel (onglet 4)
     */
    Page<ExceptionalCallDocumentDTO> getExceptionalCallDocuments(Long exceptionalCallId, int page, int size);

    /**
     * Historique des événements d'un appel exceptionnel (onglet 5)
     */
    Page<ExceptionalCallHistoryDTO> getExceptionalCallHistory(Long exceptionalCallId, int page, int size);

    /**
     * Clôturer un appel exceptionnel
     * Change le statut à TERMINE et trace l'action dans le journal d'activité
     */
    void closeExceptionalCall(Long exceptionalCallId);

    //--------------------------------------------------
    // ===== PAIEMENTS / IMPAYÉS (GLOBAL SYNDIC) =====
    //--------------------------------------------------

    /**
     * Liste paginée des paiements du syndic, avec filtres optionnels résidence/année et
     * recherche optionnelle par nom de copropriétaire
     */
    PaymentListResponse getPaymentsForSyndic(Long residenceId, Integer year, int page, int size, String search);

    /**
     * Liste paginée des impayés du syndic (charges non soldées), avec filtres optionnels résidence/année
     */
    UnpaidListResponse getUnpaidForSyndic(Long residenceId, Integer year, int page, int size);

    /**
     * Relance un copropriétaire pour une charge impayée précise
     */
    void remindUnpaidItem(Long chargeCallItemId);

    /**
     * Relance tous les copropriétaires ayant une charge impayée
     * Retourne le nombre de relances envoyées
     */
    int remindAllUnpaid();
    /**
     * Dashboard "Gestion des charges" — KPIs globaux + graphiques
     * residenceId optionnel : sert uniquement pour le camembert (répartition par poste),
     * défaut sur la première résidence active du syndic si non fourni
     */
    ChargeDashboardDTO getChargeDashboard(Long residenceId);

    // year : exercice affiché (budgets, appels, encaissements, impayés, graphiques) ; null = année en cours
    ChargeDashboardDTO getChargeDashboard(Long residenceId, Integer year);



}
