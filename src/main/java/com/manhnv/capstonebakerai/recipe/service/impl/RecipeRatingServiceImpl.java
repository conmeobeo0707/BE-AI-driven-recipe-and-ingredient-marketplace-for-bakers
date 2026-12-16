package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRatingRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeRatingResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeRating;
import com.manhnv.capstonebakerai.recipe.event.RatingCreatedEvent;
import com.manhnv.capstonebakerai.recipe.enums.RecipeInteractionType;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeRatingErrorCode;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeRatingMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRatingRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeRatingService;
import com.manhnv.capstonebakerai.recipe.service.RecipeInteractionService;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RecipeRatingServiceImpl implements RecipeRatingService {

    private final RecipeRatingRepository repository;
    private final RecipeRepository recipeRepository;
    private final CustomerRepository customerRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final RecipeInteractionService interactionService;
    private final UserSummaryService userSummaryService;

    @Override
    public PageResponse<RecipeRatingResponse> getAll(String search, Pageable pageable) {
        Pageable validatedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());

        Integer parsedScore = null;
        if (search != null && !search.isBlank()) {
            try {
                parsedScore = Integer.parseInt(search.trim());
            } catch (NumberFormatException ignored) {
                parsedScore = null;
            }
        }

        Page<RecipeRating> page = (parsedScore != null)
                ? repository.findByScore(parsedScore, validatedPageable)
                : repository.findAll(validatedPageable);

        return toPageResponse(page);
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeRatingResponse getById(UUID id) {
        RecipeRating entity = repository.findById(id).orElseThrow(() -> new AppException(RecipeRatingErrorCode.RATING_NOT_FOUND));
        return toResponse(entity);
    }

    @Override
    @Transactional
    public RecipeRatingResponse create(RecipeRatingRequest request) {
        validateScore(request.getScore());

        Recipe recipe = recipeRepository.findById(request.getRecipeId())
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        requirePublished(recipe);
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        Customer customer = customerRepository.findByUser_UserId(currentUserId)
                .orElseThrow(() -> new AppException(RecipeRatingErrorCode.CUSTOMER_NOT_FOUND));

        if (repository.existsByRecipe_IdAndCustomer_Id(request.getRecipeId(), customer.getId())) {
            throw new AppException(RecipeRatingErrorCode.RATING_ALREADY_EXISTS);
        }

        RecipeRating entity = RecipeRatingMapper.toEntity(request, recipe, customer);

        RecipeRating saved = repository.saveAndFlush(entity);
        refreshRecipeAverageRating(recipe.getId());
        interactionService.record(
                customer.getId(), recipe.getId(), RecipeInteractionType.RATING,
                request.getScore(),
                request.getRecommId());

        eventPublisher.publishEvent(new RatingCreatedEvent(
                saved.getId(),
                currentUserId,
                recipe.getId(),
                recipe.getTitle(),
                recipe.getUser().getUserId(),
                request.getScore()
        ));

        recipeRepository.incrementRatingCount(recipe.getId());
        return toResponse(saved);
    }

    @Override
    @Transactional
    public RecipeRatingResponse update(UUID id, RecipeRatingRequest request) {
        validateScore(request.getScore());

        RecipeRating existing = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeRatingErrorCode.RATING_NOT_FOUND));

        UUID currentUserId = SecurityUtils.getCurrentUserId();
        Customer customer = customerRepository.findByUser_UserId(currentUserId)
                .orElseThrow(() -> new AppException(RecipeRatingErrorCode.CUSTOMER_NOT_FOUND));
        if (!existing.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(RecipeRatingErrorCode.RATING_NOT_FOUND);
        }

        Recipe recipe = recipeRepository.findById(request.getRecipeId())
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        requirePublished(recipe);

        UUID previousRecipeId = existing.getRecipe().getId();
        boolean recipeChanged = !previousRecipeId.equals(recipe.getId());
        if (recipeChanged && repository.existsByRecipe_IdAndCustomer_Id(recipe.getId(), customer.getId())) {
            throw new AppException(RecipeRatingErrorCode.RATING_ALREADY_EXISTS);
        }

        existing.setRecipe(recipe);
        existing.setCustomer(customer);
        existing.setScore(request.getScore());

        RecipeRating saved = repository.saveAndFlush(existing);
        refreshRecipeAverageRating(recipe.getId());
        if (!previousRecipeId.equals(recipe.getId())) {
            refreshRecipeAverageRating(previousRecipeId);
        }
        interactionService.record(
                customer.getId(), recipe.getId(), RecipeInteractionType.RATING,
                request.getScore(),
                request.getRecommId());
        if (recipeChanged) {
            interactionService.remove(customer.getId(), previousRecipeId, RecipeInteractionType.RATING);
            recipeRepository.decrementRatingCount(previousRecipeId);
            recipeRepository.incrementRatingCount(recipe.getId());
        }
        return toResponse(saved);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        RecipeRating existing = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeRatingErrorCode.RATING_NOT_FOUND));
        Customer customer = customerRepository.findByUser_UserId(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new AppException(RecipeRatingErrorCode.CUSTOMER_NOT_FOUND));
        if (!existing.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(RecipeRatingErrorCode.RATING_NOT_FOUND);
        }
        UUID recipeId = existing.getRecipe().getId();
        repository.delete(existing);
        repository.flush();
        refreshRecipeAverageRating(recipeId);
        interactionService.remove(customer.getId(), recipeId, RecipeInteractionType.RATING);
        recipeRepository.decrementRatingCount(recipeId);
    }

    @Override
    public PageResponse<RecipeRatingResponse> getByCustomerId(UUID customerId, String search, Pageable pageable) {
        Pageable validatedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());

        Integer parsedScore = null;
        if (search != null && !search.isBlank()) {
            try {
                parsedScore = Integer.parseInt(search.trim());
            } catch (NumberFormatException ignored) {
                parsedScore = null;
            }
        }

        Page<RecipeRating> page = (parsedScore != null)
                ? repository.findByCustomer_IdAndScore(customerId, parsedScore, validatedPageable)
                : repository.findByCustomer_Id(customerId, validatedPageable);

        return toPageResponse(page);
    }

    @Override
    public PageResponse<RecipeRatingResponse> getByRecipeId(UUID recipeId, String search, Pageable pageable) {
        Pageable validatedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());

        Integer parsedScore = null;
        if (search != null && !search.isBlank()) {
            try {
                parsedScore = Integer.parseInt(search.trim());
            } catch (NumberFormatException ignored) {
                parsedScore = null;
            }
        }

        Page<RecipeRating> page = (parsedScore != null)
                ? repository.findByRecipe_IdAndScore(recipeId, parsedScore, validatedPageable)
                : repository.findByRecipe_Id(recipeId, validatedPageable);

        return toPageResponse(page);
    }

    private RecipeRatingResponse toResponse(RecipeRating entity) {
        UUID userId = RecipeRatingMapper.raterUserId(entity);
        Map<UUID, UserSummaryResponse> summaries = userId == null
                ? Map.of()
                : userSummaryService.getSummaries(List.of(userId));
        return RecipeRatingMapper.toDTO(entity, summaries);
    }

    /** Resolves rater names/avatars for the whole page in one batched lookup (no N+1). */
    private PageResponse<RecipeRatingResponse> toPageResponse(Page<RecipeRating> page) {
        Map<UUID, UserSummaryResponse> summaries = userSummaryService.getSummaries(page.getContent().stream()
                .map(RecipeRatingMapper::raterUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));

        List<RecipeRatingResponse> list = page.getContent().stream()
                .map(r -> RecipeRatingMapper.toDTO(r, summaries))
                .collect(Collectors.toList());

        return PageResponse.<RecipeRatingResponse>builder()
                .content(list)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    private void validateScore(Integer score) {
        if (score == null) {
            throw new AppException(RecipeRatingErrorCode.RATING_SCORE_REQUIRED);
        }
        if (score < 1 || score > 5) {
            throw new AppException(RecipeRatingErrorCode.INVALID_RATING_SCORE);
        }
    }

    private void refreshRecipeAverageRating(UUID recipeId) {
        BigDecimal averageRating = repository.findAverageRatingByRecipeId(recipeId);
        Recipe recipe = recipeRepository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        recipe.setAverageRating(averageRating);
        recipeRepository.save(recipe);
    }

    // Role (CUSTOMER) is enforced by @PreAuthorize; the recipe status needs the recipe from the database.
    private static void requirePublished(Recipe recipe) {
        if (recipe == null || recipe.getRecipeStatus() != RecipeStatus.PUBLISHED) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        }
    }
}
