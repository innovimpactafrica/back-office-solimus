package com.example.solimus.services.syndic.residence;

import com.example.solimus.dtos.syndic.residence.*;
import com.example.solimus.dtos.syndic.settings.FacilityTypeDTO;
import com.example.solimus.enums.CommonFacilityStatus;
import com.example.solimus.enums.FacilityCategory;
import com.example.solimus.enums.PropertyRentalStatus;
import com.example.solimus.enums.ResidenceHealthStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface SyndicResidenceService {

    // Création en un seul appel : infos générales + lots + équipements + sécurité, en une transaction
    ResidenceDTO createResidenceFull(CreateResidenceFullDTO dto, MultipartFile photo);

    // Ajouter un ou plusieurs lots à une résidence déjà créée
    List<PropertyDTO> addProperties(Long residenceId, List<AddPropertyDTO> properties);

    // Modifier un lot/appartement — areaWarning non null si la modification laisse un
    // écart de superficie (non bloquant, à afficher côté front via le header HTTP, voir le controller)
    PropertyUpdateResult updateProperty(Long residenceId, Long propertyId, UpdatePropertyDTO dto);

    // Supprimer un lot/appartement
    void deleteProperty(Long residenceId, Long propertyId);

    // Superficie restante disponible pour ajouter des lots — consommé en temps réel par le
    // formulaire d'ajout d'appartement
    RemainingAreaDTO getRemainingArea(Long residenceId);

    // Lister les lots d'une résidence (paginé)
    Page<PropertyListDTO> getPropertiesPaginated(Long residenceId, Integer page, Integer size);

    // Lister les lots d'une résidence avec filtres (paginé, pour onglet Appartements)
    Page<PropertyListItemDTO> getPropertiesPaginatedWithFilters(
            Long residenceId, String search, Integer floor, PropertyRentalStatus status, Integer page, Integer size);

    // Ajouter un locataire à un lot déjà attribué à un propriétaire
    PropertyDTO addTenant(Long residenceId, Long propertyId, String firstName, String lastName,
                          String email, String phone, MultipartFile photo);

    // Lister les équipements communs d'une résidence avec filtres (onglet Biens communs)
    List<CommonFacilityListItemDTO> getCommonFacilitiesWithFilters(
            Long residenceId, String search, CommonFacilityStatus status);

    // Détail d'un équipement commun (onglet Biens communs)
    CommonFacilityDetailDTO getCommonFacilityDetail(Long residenceId, Long facilityId);

    // Kanban des interventions (onglet Travaux)
    InterventionKanbanResponseDTO getInterventionsKanban(Long residenceId);

    // Évolution mensuelle des paiements collectés (onglet Finances)
    List<MonthlyPaymentDTO> getMonthlyPaymentsEvolution(Long residenceId, Integer year);

    // Répartition du budget prévisionnel par catégorie (onglet Finances)
    ExpenseBreakdownDTO getExpensesBreakdown(Long residenceId, Integer year);

    // Liste des appels de charges par copropriétaire (onglet Finances)
    List<ChargeCallItemSummaryDTO> getChargeCallsSummary(Long residenceId);

    // Liste des transactions récentes du wallet (onglet Finances)
    List<WalletTransactionDTO> getRecentWalletTransactions(Long residenceId, Integer limit);

    // Journal d'activité d'une résidence (panneau Activité Récente)
    Page<ActivityLogItemDTO> getActivityLog(Long residenceId, int page, int size, String scope);

    // Modifier les informations générales d'une résidence (mise à jour partielle)
    void updateResidence(Long residenceId, CreateResidenceDTO dto, MultipartFile photo);

    // Lister tous les types de biens (pour dropdown lors de la création d'un lot)
    Page<PropertyTypeDTO> getAllPropertyTypes(int page, int size);

    // Lister les copropriétaires pour l'affectation d'un lot
    List<CoOwnerSelectionDTO> searchCoOwnersForSelection(String search);

    //  Étape 3 — Lister les types d'équipement avec leurs champs
    Page<FacilityTypeDTO> getFacilityTypes(int page, int size);

    // Biens communs (types du catalogue) actifs pas encore affectés à la résidence
    Page<FacilityTypeDTO> getAssignableFacilityTypes(Long residenceId, String search, FacilityCategory category, int page, int size);

    // Affecter un ou plusieurs biens communs à une résidence existante (tout ou rien)
    List<CommonFacilityListItemDTO> assignCommonFacilities(Long residenceId, AssignCommonFacilitiesDTO dto);

    // Retirer un bien commun d'une résidence (le type du catalogue est conservé)
    void removeCommonFacility(Long residenceId, Long facilityId);

    //  Étape 3 — Mettre à jour les options de sécurité d'une résidence
    void updateSecurityFeatures(Long residenceId, UpdateSecurityFeaturesDTO dto);

    // Étape 3 — Lister les options de sécurité disponibles (labels)
    List<SecurityFeatureLabelDTO> getSecurityFeatures();

    // Lister les résidences du syndic connecté (pour dropdowns)
    List<ResidenceDTO> getMesResidences();

    // Statistiques du bandeau d'indicateurs (appelé une seule fois au chargement)
    ResidenceHeaderStatsDTO getResidenceStats(Long residenceId);

    // Contenu de l'onglet Vue générale (indépendant du bandeau)
    ResidenceDetailDTO getResidenceGeneralView(Long residenceId);

    // ===== CONTACTS CLÉS (sur une résidence déjà créée) =====

    // Ajoute un contact clé à une résidence — réutilise ContactInputDTO (déjà utilisé à la création)
    ResidenceDetailDTO.KeyContactDTO addResidenceContact(Long residenceId, ContactInputDTO dto);

    // Modifie un contact clé existant
    ResidenceDetailDTO.KeyContactDTO updateResidenceContact(Long residenceId, Long contactId, ContactInputDTO dto);

    // Supprime un contact clé précis (pas tous les contacts de la résidence)
    void deleteResidenceContact(Long residenceId, Long contactId);

    // ===== DASHBOARD RÉSIDENCES =====

    // Statistiques globales du dashboard (bandeau de KPIs)
    ResidenceDashboardStatsDTO getDashboardStats();

    // Liste paginée et filtrée des résidences (cartes)
    Page<ResidenceCardDTO> getResidencesPaginated(String search, String city, ResidenceHealthStatus status, Integer page, Integer size);
}