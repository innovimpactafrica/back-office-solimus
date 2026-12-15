package com.example.solimus.services.provider.request;

import com.example.solimus.dtos.syndic.settings.EstimatedDelayDTO;
import com.example.solimus.dtos.provider.request.*;
import com.example.solimus.entities.*;
import com.example.solimus.enums.*;
import com.example.solimus.exceptions.BadRequestException;
import com.example.solimus.exceptions.ForbiddenException;
import com.example.solimus.exceptions.ResourceNotFoundException;
import com.example.solimus.repositories.EstimatedDelayRepository;
import com.example.solimus.repositories.InterventionRequestRepository;
import com.example.solimus.repositories.QuoteItemRepository;
import com.example.solimus.repositories.QuoteRepository;
import com.example.solimus.repositories.UserRepository;
import com.example.solimus.repositories.ProviderProfileRepository;
import com.example.solimus.dtos.provider.eligibility.ProviderEligibilityDTO;
import com.example.solimus.services.provider.eligibility.ProviderEligibilityService;
import com.example.solimus.services.travaux.InterventionBroadcastService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import java.util.Locale;
import com.example.solimus.utils.VatUtil;
import com.example.solimus.services.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProviderRequestServiceImpl implements  ProviderRequestService{
    private final UserRepository userRepository;
    private final InterventionRequestRepository interventionRequestRepository;
    private final QuoteRepository quoteRepository;
    private final EstimatedDelayRepository estimatedDelayRepository;
    private final QuoteItemRepository quoteItemRepository;
    private final NotificationService notificationService;
    private final ProviderEligibilityService eligibilityService;
    private final InterventionBroadcastService broadcastService;
    private final ProviderProfileRepository providerProfileRepository;
    private final com.example.solimus.services.platform.TravauxCommissionService travauxCommissionService;

    //---------------------------------------------------
    // Demandes de Travaux non assignés
    //----------------------------------------------------
    @Override
    @Transactional(readOnly = true)
    public ProviderRequestsDTO getAvailableRequests(ProviderRequestDisplayStatus filterStatus, String search,
                                                    ProviderRequestSort sortBy, Pageable requestedPage) {

        User currentProvider = getCurrentUser();
        ProviderRequestSort sort = sortBy != null ? sortBy : ProviderRequestSort.DISTANCE;

        // Accès réservé aux prestataires dont le wallet dépasse le seuil : sinon liste vide + raison
        ProviderEligibilityDTO eligibility = eligibilityService.getEligibility(currentProvider);
        if (!eligibility.isEligible()) {
            return ProviderRequestsDTO.builder()
                    .totalReceivedRequests(interventionRequestRepository.countAllNotifiedRequests(currentProvider))
                    .requests(Page.empty(requestedPage))
                    .eligible(false)
                    .walletBalance(eligibility.getWalletBalance())
                    .minimumWalletBalanceExclusive(eligibility.getMinimumBalanceExclusive())
                    .eligibilityMessage(eligibility.getMessage())
                    .sortBy(sort)
                    .build();
        }

        // Position du prestataire : GPS récent, sinon zone de référence de son profil
        ProviderProfile profile = providerProfileRepository.findByUser(currentProvider).orElse(null);
        Optional<double[]> position = profile != null ? broadcastService.providerPosition(profile) : Optional.empty();
        Pageable pageable = PageRequest.of(requestedPage.getPageNumber(), requestedPage.getPageSize(),
                buildSort(sort, position));

        // Normalisation : null si vide, trim sinon
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim();

        // On compte toutes les demandes notifiées à ce prestataire, non assignées à lui
        long totalReceivedRequests = interventionRequestRepository.countAllNotifiedRequests(currentProvider);

        // On choisit la bonne requête, et au passage on retient QUEL statut elle représente
        Page<InterventionRequest> page;
        ProviderRequestDisplayStatus knownStatus = filterStatus;

        if (filterStatus == null) {
            // Cas particulier : pas de filtre, donc le statut N'EST PAS connu à l'avance,
            // on devra le calculer pour CHAQUE ligne individuellement
            page = interventionRequestRepository.findAllNotifiedRequests(currentProvider, normalizedSearch, pageable);
        }
        else {
            page = switch (filterStatus) {
                case REJECTED -> interventionRequestRepository.findRejectedRequests(currentProvider, normalizedSearch, pageable);
                case QUOTE_SENT -> interventionRequestRepository.findQuoteSentRequests(currentProvider, normalizedSearch, pageable);
                case PENDING_QUOTE -> interventionRequestRepository.findPendingQuoteRequests(currentProvider, normalizedSearch, pageable);
            };
        }
        // On transforme chaque InterventionRequest en DTO
        Page<ProviderRequestSummaryDTO> dtoPage = page.map(request -> {
            // Si on connaît déjà le statut (un filtre était actif), on l'utilise directement
            // Sinon (pas de filtre), on doit le calculer pour CETTE ligne précise
            ProviderRequestDisplayStatus status = knownStatus != null
                    ? knownStatus
                    : calculateDisplayStatus(request, currentProvider);

            // Convertir les chemins photos en URLs publiques directes
            List<String> photoUrls = request.getPhotoUrls() != null
                    ? request.getPhotoUrls()
                    : new ArrayList<>();

            return ProviderRequestSummaryDTO.builder()
                    .id(request.getId())
                    .title(request.getTitle())
                    .residenceName(request.getResidence() != null ? request.getResidence().getName() : "N/A")
                    .status(status)
                    .statusLabel(status.getLabel())
                    .createdAt(request.getCreatedAt())
                    .photoUrls(photoUrls)
                    .distanceKm(broadcastService.distanceKm(profile, request.getResidence()))
                    .build();
        });

        return ProviderRequestsDTO.builder()
                .totalReceivedRequests(totalReceivedRequests)
                .requests(dtoPage)
                .eligible(true)
                .walletBalance(eligibility.getWalletBalance())
                .minimumWalletBalanceExclusive(eligibility.getMinimumBalanceExclusive())
                .eligibilityMessage(eligibility.getMessage())
                .sortBy(sort)
                .build();
    }

    @Override
    public ProviderRequestDetailDTO getRequestDetails(Long requestId) {

        // 1. Récupérer le prestataire connecté
        User currentProvider = getCurrentUser();

        // Accès réservé aux prestataires dont le wallet dépasse le seuil
        eligibilityService.assertEligible(currentProvider);

        // 2. Récupérer la demande UNIQUEMENT si ce prestataire est dans la liste des notifiés
        // — un prestataire ne peut pas consulter une demande qui ne lui a pas été diffusée
        InterventionRequest request = interventionRequestRepository
                .findByIdAndNotifiedProvidersContaining(requestId, currentProvider)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Demande introuvable ou vous n'êtes pas autorisé à la consulter"));

        // 3. Sécurité : Si un autre prestataire a été sélectionné pour cette intervention,
        // l'accès est bloqué car ce prestataire a été refusé
        if (request.getSelectedProvider() != null && !request.getSelectedProvider().getId().equals(currentProvider.getId())) {
            throw new ForbiddenException("Un autre prestataire a été sélectionné pour cette intervention. Vous ne pouvez plus consulter ses détails.");
        }

        // 4. Déterminer le contact selon le mode de gestion
        // — SYNDIC → syndic, OWNER → propriétaire
        User contact = request.getManagementMode() == InterventionManagementMode.SYNDIC
                ? request.getSyndic()
                : request.getOwner();

        // 5. Convertir les chemins photos en URLs publiques directes
        List<String> photoUrls = request.getPhotoUrls() != null
                ? request.getPhotoUrls()
                : new ArrayList<>();

        // 6. Calculer le statut affiché pour CE prestataire précis / Déjà en listant, on liste que les demandes où il n'a pas été choisi,
        // donc on sait déjà qu'il n'est pas choisi (même en détail, puisqu'on vient de la liste)
        ProviderRequestDisplayStatus displayStatus = calculateDisplayStatus(request, currentProvider);

        // 7. Assembler et retourner le DTO
        return ProviderRequestDetailDTO.builder()
                .id(request.getId())
                .title(request.getTitle())
                .residenceName(request.getResidence() != null ? request.getResidence().getName() : "N/A")
                .status(displayStatus)
                .statusLabel(displayStatus.getLabel())
                .description(request.getDescription())
                .createdAt(request.getCreatedAt())
                .photoUrls(photoUrls)
                .contactPhone(contact != null ? contact.getPhone() : "N/A")
                .contactEmail(contact != null ? contact.getEmail() : "N/A")
                .workflowSteps(buildWorkflowSteps(request))
                .distanceKm(providerProfileRepository.findByUser(currentProvider)
                        .map(p -> broadcastService.distanceKm(p, request.getResidence()))
                        .orElse(null))
                .build();
    }

    // =========================================================================
    // CRÉATION DE DEVIS
    // =========================================================================

    @Override
    @Transactional
    public void createQuote(CreateQuoteDTO dto) {
        // 1. Récupérer le prestataire connecté
        User provider = getCurrentUser();

        // Envoyer un devis suppose de voir la demande : même seuil de wallet
        eligibilityService.assertEligible(provider);

        // 2. Récupération sécurisée : on ne trouve la demande QUE si le prestataire y
        // est rattaché
        InterventionRequest request = interventionRequestRepository
                .findByIdAndNotifiedProvidersContaining(dto.getInterventionRequestId(), provider)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Demande introuvable ou vous n'êtes pas autorisé à répondre à cette demande."));

        // 3. Vérifier que la demande accepte encore des devis (Statut PENDING)
        if (request.getStatus() != InterventionStatus.PENDING) {
            throw new BadRequestException("Cette demande n'accepte plus de nouveaux devis.");
        }

        // 4. Vérifier que ce prestataire n'a pas déjà soumis un devis
        if (quoteRepository.existsByInterventionRequestAndProvider(request, provider)) {
            throw new BadRequestException("Vous avez déjà soumis un devis pour cette demande d'intervention.");
        }

        // 5. Récupération de l'option de délai choisie dans le dropdown
        EstimatedDelay delay = estimatedDelayRepository.findById(dto.getEstimatedDelayId())
                .orElseThrow(() -> new ResourceNotFoundException("Délai estimé introuvable"));

        // 6. Initialisation de l'entité Quote
        Quote quote = new Quote();
        quote.setProvider(provider);
        quote.setInterventionRequest(request);
        quote.setEstimatedDelay(delay);
        quote.setAdditionalComments(dto.getAdditionalComments());
        quote.setTaxRate(VatUtil.VAT_RATE); // TVA 18 % appliquée côté serveur, jamais saisie par le prestataire

        // 7. Gestion du statut (Brouillon vs Envoi Officiel)
        if (dto.isDraft()) {
            quote.setStatus(QuoteStatus.DRAFT);
        } else {
            quote.setStatus(QuoteStatus.SENT);
        }

        // 8. Traitement des lignes du devis (Main d'œuvre et Matériel)
        if (dto.getItems() != null) {
            List<QuoteItem> items = dto.getItems().stream().map(itemDto -> {
                QuoteItem item = new QuoteItem();
                item.setDescription(itemDto.getDescription());
                item.setQuantity(itemDto.getQuantity());
                item.setUnitPrice(itemDto.getUnitPrice());
                item.setType(itemDto.getType()); // Catégorisation pour le calcul automatique des totaux
                item.setQuote(quote);
                return item;
            }).collect(Collectors.toList());
            quote.setItems(items);
        }

        // 9. Sauvegarde finale (Hibernate calculera les totaux via @PrePersist)
        Quote saved = quoteRepository.save(quote);

        // 9 bis. Un devis envoyé doit être couvert par le wallet : la commission Solimus de ce devis sera
        // débitée automatiquement à la fin des travaux (rollback complet si le solde est insuffisant)
        if (saved.getStatus() == QuoteStatus.SENT) {
            travauxCommissionService.assertProviderCanCover(provider, request, saved.getTotalAmount());
        }

        // 10. Référence fixée à partir de l'id auto-généré (garanti unique par la base)
        saved.setReference("DEV-" + String.format("%06d", saved.getId()));
        quoteRepository.save(saved);

        if (saved.getStatus() == QuoteStatus.SENT) {
            notifyQuoteReceived(request, saved, provider);
        }
    }

    // =========================================================================
    // MISE À JOUR ET SUPPRESSION DE DEVIS
    // =========================================================================

    @Override
    @Transactional
    public void updateQuote(Long quoteId, UpdateQuoteDTO dto) {
        User provider = getCurrentUser();

        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new ResourceNotFoundException("Devis introuvable"));

        // Vérifier que le devis appartient au prestataire
        if (!quote.getProvider().getId().equals(provider.getId())) {
            throw new ForbiddenException("Vous n'êtes pas autorisé à modifier ce devis");
        }

        // Vérifier que le devis n'est pas encore accepté
        if (quote.getStatus() == QuoteStatus.ACCEPTED) {
            throw new BadRequestException("Impossible de modifier un devis qui a été accepté");
        }

        // Mise à jour partielle des champs
        if (dto.getEstimatedDelayId() != null) {
            EstimatedDelay delay = estimatedDelayRepository.findById(dto.getEstimatedDelayId())
                    .orElseThrow(() -> new ResourceNotFoundException("Délai estimé introuvable"));
            quote.setEstimatedDelay(delay);
        }
        if (dto.getAdditionalComments() != null) {
            quote.setAdditionalComments(dto.getAdditionalComments());
        }
        boolean wasDraft = quote.getStatus() == QuoteStatus.DRAFT;
        if (dto.getIsDraft() != null) {
            quote.setStatus(dto.getIsDraft() ? QuoteStatus.DRAFT : QuoteStatus.SENT);
        }
        // TVA 18 % réappliquée à chaque modification (y compris un devis historique sans TVA encore
        // modifiable) — les totaux HT/TVA/TTC sont recalculés par Quote.calculateTotals (@PreUpdate)
        quote.setTaxRate(VatUtil.VAT_RATE);
        if (dto.getItems() != null) {
            // Supprimer les anciens items via le repository
            quoteItemRepository.deleteByQuoteId(quoteId);
            // Créer une nouvelle liste pour remplacer complètement l'ancienne
            List<QuoteItem> newItems = new ArrayList<>();
            for (QuoteItemDTO itemDto : dto.getItems()) {
                QuoteItem item = new QuoteItem();
                item.setDescription(itemDto.getDescription());
                item.setQuantity(itemDto.getQuantity());
                item.setUnitPrice(itemDto.getUnitPrice());
                item.setType(itemDto.getType());
                item.setQuote(quote);
                newItems.add(item);
            }
            quote.setItems(newItems);
        }

        quoteRepository.save(quote);
        // Totaux TTC recalculés ici (sans attendre le @PreUpdate du flush) pour contrôler la commission
        if (quote.getStatus() == QuoteStatus.SENT) {
            quote.calculateTotals();
            travauxCommissionService.assertProviderCanCover(provider, quote.getInterventionRequest(), quote.getTotalAmount());
        }

        // Brouillon envoyé pour la première fois → le demandeur est prévenu, comme à la création
        if (wasDraft && quote.getStatus() == QuoteStatus.SENT) {
            notifyQuoteReceived(quote.getInterventionRequest(), quote, provider);
        }
    }

    // Prévient le décideur (syndic en mode SYNDIC, copropriétaire en mode OWNER) qu'un devis est
    // arrivé — mécanisme existant NotificationService.sendPush (ligne Notification + push, sans
    // jamais faire échouer l'appelant)
    private void notifyQuoteReceived(InterventionRequest request, Quote quote, User provider) {
        User recipient = request.getManagementMode() == InterventionManagementMode.SYNDIC
                ? request.getSyndic()
                : request.getOwner();
        if (recipient == null) {
            return;
        }
        notificationService.sendPush(recipient.getId(), "Nouveau devis reçu",
                provider.getFirstName() + " " + provider.getLastName() + " a envoyé un devis ("
                        + quote.getTotalAmount() + " FCFA TTC) pour \"" + request.getTitle() + "\".");
    }

    @Override
    @Transactional
    public void deleteQuote(Long quoteId) {
        User provider = getCurrentUser();

        Quote quote = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new ResourceNotFoundException("Devis introuvable"));

        // Vérifier que le devis appartient au prestataire
        if (!quote.getProvider().getId().equals(provider.getId())) {
            throw new ForbiddenException("Vous n'êtes pas autorisé à supprimer ce devis");
        }

        // Vérifier que le devis n'est pas encore accepté
        if (quote.getStatus() == QuoteStatus.ACCEPTED) {
            throw new BadRequestException("Impossible de supprimer un devis qui a été accepté");
        }

        quoteRepository.delete(quote);
    }

    // =========================================================================
    // LISTAGE DES DÉLAIS D'ESTIMATION
    // =========================================================================

    @Override
    @Transactional(readOnly = true)
    public List<EstimatedDelayDTO> getEstimatedDelays(Long interventionRequestId) {
        // Les délais estimés sont propres à chaque syndic — on résout le syndic via la
        // résidence de l'intervention pour laquelle ce devis est soumis
        InterventionRequest request = interventionRequestRepository.findById(interventionRequestId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));
        Long syndicId = request.getResidence().getSyndic().getId();

        return estimatedDelayRepository.findBySyndicId(syndicId).stream()
                .map(delay -> EstimatedDelayDTO.builder()
                        .id(delay.getId())
                        .label(delay.getLabel())
                        .days(delay.getDays())
                        .build())
                .collect(Collectors.toList());
    }

    //---------------------------------------------------
    // Méthodes utilitaires
    //----------------------------------------------------

    //***** Récupérer l'utilisateur connecté *****//
    @Override
    @Transactional(readOnly = true)
    public ProviderEligibilityDTO getEligibility() {
        return eligibilityService.getEligibility(getCurrentUser());
    }

    @Override
    @Transactional(readOnly = true)
    public com.example.solimus.dtos.provider.eligibility.CommissionEstimateDTO estimateCommission(Long requestId,
                                                                                                 java.math.BigDecimal amount) {
        User provider = getCurrentUser();
        if (amount == null || amount.signum() < 0) {
            throw new BadRequestException("Le montant TTC du devis doit être positif ou nul");
        }
        // Même périmètre que le détail : seulement une demande proposée à ce prestataire
        InterventionRequest request = interventionRequestRepository
                .findByIdAndNotifiedProvidersContaining(requestId, provider)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));
        var split = travauxCommissionService.split(request, amount);
        java.math.BigDecimal balance = travauxCommissionService.walletBalanceOf(provider.getId());
        boolean sufficient = balance.compareTo(split.commission()) >= 0;
        java.math.BigDecimal missing = sufficient ? java.math.BigDecimal.ZERO : split.commission().subtract(balance);
        return com.example.solimus.dtos.provider.eligibility.CommissionEstimateDTO.builder()
                .commissionRate(split.rate())
                .quoteAmount(split.gross())
                .commission(split.commission())
                .walletBalance(balance)
                .sufficient(sufficient)
                .missingAmount(missing)
                .message(sufficient
                        ? "Commission Solimus de " + split.commission().toPlainString()
                          + " FCFA, débitée automatiquement de votre wallet à la fin des travaux."
                        : "Solde insuffisant : rechargez votre compte d'au moins " + missing.toPlainString()
                          + " FCFA pour envoyer ce devis.")
                .build();
    }

    // Tri DISTANCE : distance au carré (approximation équirectangulaire, monotone avec la vraie distance
    // à l'échelle d'une ville) calculée en base, puis la plus récente. Valeurs numériques issues de la
    // position du prestataire (jamais d'une saisie utilisateur), formatées en Locale.ROOT.
    private static Sort buildSort(ProviderRequestSort sort, Optional<double[]> position) {
        Sort recent = Sort.by(Sort.Direction.DESC, "createdAt");
        if (sort != ProviderRequestSort.DISTANCE || position.isEmpty()) {
            return recent;
        }
        double lat = position.get()[0];
        double lon = position.get()[1];
        double cosLat = Math.cos(Math.toRadians(lat));
        String dLat = "(" + minus("i.residence.latitude", lat) + ")";
        String dLon = String.format(Locale.ROOT, "((%s) * %.7f)", minus("i.residence.longitude", lon), cosLat);
        return JpaSort.unsafe(Sort.Direction.ASC, "(CASE WHEN i.residence.latitude IS NULL THEN 1 ELSE 0 END)")
                .and(JpaSort.unsafe(Sort.Direction.ASC, "(" + dLat + " * " + dLat + " + " + dLon + " * " + dLon + ")"))
                .and(recent);
    }

    // "colonne - valeur" sans jamais produire "--" : Hibernate retire les parenthèses autour d'un littéral
    // négatif, et "longitude--17.44" ouvrirait un commentaire SQL (tout le Sénégal a une longitude négative).
    private static String minus(String column, double value) {
        return value < 0
                ? String.format(Locale.ROOT, "%s + %.7f", column, -value)
                : String.format(Locale.ROOT, "%s - %.7f", column, value);
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Prestataire non trouvé"));

    }

    //***** Applique la règle métier pour déterminer le statut affiché à ce prestataire précis.
    // Précondition : cette méthode suppose que la demande (request) fait déjà partie de la liste des demandes notifiées à ce prestataire (currentProvider), ET qu'elle
    // n'a pas été assignée à lui (selectedProvider != currentProvider) *****//
    private ProviderRequestDisplayStatus calculateDisplayStatus(InterventionRequest request, User currentProvider) {

        // Cas 1 — un AUTRE prestataire a été choisi pour cette demande
        // (on sait que ce n'est pas MOI grâce à la précondition ci-dessus)
        if (request.getSelectedProvider() != null) {
            return ProviderRequestDisplayStatus.REJECTED;
        }

        // Cas 2 — personne n'a encore été choisi, on vérifie si MOI j'ai déjà soumis un devis
        boolean hasAlreadySubmittedQuote = quoteRepository
                .existsByInterventionRequestAndProvider(request, currentProvider);

        if (hasAlreadySubmittedQuote) {
            return ProviderRequestDisplayStatus.QUOTE_SENT;
        }

        // Cas 3 — je n'ai encore rien soumis, et personne n'a été choisi
        return ProviderRequestDisplayStatus.PENDING_QUOTE;
    }

    //***** Construit les 6 étapes du workflow pour une demande d'intervention *****//
    private List<WorkflowStepDTO> buildWorkflowSteps(InterventionRequest request) {
        List<WorkflowStepDTO> steps = new ArrayList<>();

        // Étape 1 : Demande reçue
        steps.add(WorkflowStepDTO.builder()
                .label("Demande reçue")
                .completed(true)
                .date(request.getCreatedAt())
                .build());

        // Étape 2 : Devis envoyé (si le prestataire a soumis un devis)
        User currentProvider = getCurrentUser();
        Optional<Quote> quoteOpt = quoteRepository.findByInterventionRequestAndProvider(request, currentProvider);
        steps.add(WorkflowStepDTO.builder()
                .label("Devis envoyé")
                .completed(quoteOpt.isPresent())
                .date(quoteOpt.map(Quote::getCreatedAt).orElse(null)) //si le Optional contient un Quote, on extrait sa date ; sinon on retourne null
                .build());

        // Étape 3 : Devis accepté (si un prestataire a été sélectionné)
        steps.add(WorkflowStepDTO.builder()
                .label("Devis accepté")
                .completed(request.getSelectedProvider() != null)
                .date(request.getQuoteAcceptedAt())
                .build());

        // Étape 4 : Travaux commencés
        steps.add(WorkflowStepDTO.builder()
                .label("Travaux commencés")
                .completed(request.getStartedAt() != null)
                .date(request.getStartedAt())
                .build());

        // Étape 5 : Travaux terminés
        steps.add(WorkflowStepDTO.builder()
                .label("Travaux terminés")
                .completed(request.getFinishedAt() != null)
                .date(request.getFinishedAt())
                .build());

        // Étape 6 : Validation finale
        steps.add(WorkflowStepDTO.builder()
                .label("Validation finale")
                .completed(request.getValidatedAt() != null)
                .date(request.getValidatedAt())
                .build());

        return steps;
    }

}
