package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeBookmarkRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeBookmarkResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeBookmark;
import com.manhnv.capstonebakerai.recipe.enums.RecipeInteractionType;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeBookmarkErrorCode;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeBookmarkMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeBookmarkRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeBookmarkService;
import com.manhnv.capstonebakerai.recipe.service.RecipeInteractionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecipeBookmarkServiceImpl implements RecipeBookmarkService {

    private final RecipeBookmarkRepository repository;
    private final RecipeRepository recipeRepository;
    private final CustomerRepository customerRepository;
    private final RecipeInteractionService interactionService;

    private static final Set<String> BOOKMARK_VIEWER_ROLES = Set.of("ROLE_ADMIN", "ROLE_MANAGER");

    private static boolean canViewAllBookmarks() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> BOOKMARK_VIEWER_ROLES.contains(a.getAuthority()));
    }

    private UUID currentCustomerId() {
        return customerRepository.findByUser_UserId(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new AccessDeniedException("Access denied"))
                .getId();
    }

    @Override
    public PageResponse<RecipeBookmarkResponse> getAll(Pageable pageable) {
        Pageable validatedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());

        Page<RecipeBookmark> page = canViewAllBookmarks()
                ? repository.findAll(validatedPageable)
                : repository.findByCustomer_Id(currentCustomerId(), validatedPageable);

        List<RecipeBookmarkResponse> list = page.map(RecipeBookmarkMapper::toDTO).toList();

        return PageResponse.<RecipeBookmarkResponse>builder()
                .content(list)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    @Override
    public RecipeBookmarkResponse getById(UUID id) {
        RecipeBookmark entity = repository.findById(id).orElseThrow(() -> new AppException(RecipeBookmarkErrorCode.BOOKMARK_NOT_FOUND));
        if (!canViewAllBookmarks() && !entity.getCustomer().getId().equals(currentCustomerId())) {
            throw new AccessDeniedException("Access denied");
        }
        return RecipeBookmarkMapper.toDTO(entity);
    }

    @Override
    @Transactional
    public RecipeBookmarkResponse create(RecipeBookmarkRequest request) {
        Recipe recipe = recipeRepository.findById(request.getRecipeId())
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        requirePublished(recipe);
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        Customer customer = customerRepository.findByUser_UserId(currentUserId)
                .orElseThrow(() -> new AppException(RecipeBookmarkErrorCode.CUSTOMER_NOT_FOUND));

        if (repository.existsByRecipe_IdAndCustomer_Id(request.getRecipeId(), customer.getId())) {
            throw new AppException(RecipeBookmarkErrorCode.BOOKMARK_ALREADY_EXISTS);
        }

        RecipeBookmark entity = RecipeBookmarkMapper.toEntity(request, recipe, customer);

        RecipeBookmark saved = repository.save(entity);
        interactionService.record(
                customer.getId(), recipe.getId(), RecipeInteractionType.BOOKMARK,
                null,
                request.getRecommId()
        );
        recipeRepository.incrementBookmarkCount(recipe.getId());
        return RecipeBookmarkMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public RecipeBookmarkResponse update(UUID id, RecipeBookmarkRequest request) {
        RecipeBookmark existing = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeBookmarkErrorCode.BOOKMARK_NOT_FOUND));

        Recipe recipe = recipeRepository.findById(request.getRecipeId())
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        requirePublished(recipe);
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        Customer customer = customerRepository.findByUser_UserId(currentUserId)
                .orElseThrow(() -> new AppException(RecipeBookmarkErrorCode.CUSTOMER_NOT_FOUND));

        if (!existing.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(RecipeBookmarkErrorCode.BOOKMARK_NOT_FOUND);
        }

        UUID previousRecipeId = existing.getRecipe().getId();
        boolean recipeChanged = !previousRecipeId.equals(recipe.getId());
        if (recipeChanged && repository.existsByRecipe_IdAndCustomer_Id(recipe.getId(), customer.getId())) {
            throw new AppException(RecipeBookmarkErrorCode.BOOKMARK_ALREADY_EXISTS);
        }
        existing.setRecipe(recipe);
        RecipeBookmark saved = repository.save(existing);
        if (recipeChanged) {
            interactionService.remove(customer.getId(), previousRecipeId, RecipeInteractionType.BOOKMARK);
            interactionService.record(
                    customer.getId(), recipe.getId(), RecipeInteractionType.BOOKMARK,
                    null,
                    request.getRecommId()
            );
            recipeRepository.decrementBookmarkCount(previousRecipeId);
            recipeRepository.incrementBookmarkCount(recipe.getId());
        }
        return RecipeBookmarkMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        RecipeBookmark existing = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeBookmarkErrorCode.BOOKMARK_NOT_FOUND));
        Customer customer = customerRepository.findByUser_UserId(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new AppException(RecipeBookmarkErrorCode.CUSTOMER_NOT_FOUND));
        if (!existing.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(RecipeBookmarkErrorCode.BOOKMARK_NOT_FOUND);
        }
        UUID recipeId = existing.getRecipe().getId();
        repository.delete(existing);
        interactionService.remove(customer.getId(), recipeId, RecipeInteractionType.BOOKMARK);
        recipeRepository.decrementBookmarkCount(recipeId);
    }

    @Override
    public PageResponse<RecipeBookmarkResponse> getByCustomerId(UUID customerId, Pageable pageable) {
        if (!canViewAllBookmarks() && !customerId.equals(currentCustomerId())) {
            throw new AccessDeniedException("Access denied");
        }
        Pageable validatedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());

        // Only bookmarks of PUBLISHED recipes: the count and the saved-recipes screen must match what the customer can open.
        Page<RecipeBookmark> page = repository.findByCustomer_IdAndRecipe_RecipeStatus(
                customerId, RecipeStatus.PUBLISHED, validatedPageable);

        List<RecipeBookmarkResponse> list = page.map(RecipeBookmarkMapper::toDTO).toList();

        return PageResponse.<RecipeBookmarkResponse>builder()
                .content(list)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    @Override
    public PageResponse<RecipeBookmarkResponse> getByRecipeId(UUID recipeId, Pageable pageable) {
        Pageable validatedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());

        Page<RecipeBookmark> page = repository.findByRecipe_Id(recipeId, validatedPageable);

        List<RecipeBookmarkResponse> list = page.map(RecipeBookmarkMapper::toDTO).toList();

        return PageResponse.<RecipeBookmarkResponse>builder()
                .content(list)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    // Role (CUSTOMER) is enforced by @PreAuthorize; the recipe status needs the recipe from the database.
    private static void requirePublished(Recipe recipe) {
        if (recipe == null || recipe.getRecipeStatus() != RecipeStatus.PUBLISHED) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        }
    }
}
