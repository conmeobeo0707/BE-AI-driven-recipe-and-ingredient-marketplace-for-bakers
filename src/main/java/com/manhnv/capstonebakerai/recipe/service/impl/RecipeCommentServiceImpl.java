package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeCommentRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeCommentUpdateRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeCommentResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeComment;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.event.CommentCreatedEvent;
import com.manhnv.capstonebakerai.recipe.exception.RecipeCommentErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeCommentMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeCommentRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeCommentService;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RecipeCommentServiceImpl implements RecipeCommentService {

    private static final String ROLE_ADMIN = "ROLE_ADMIN";

    private final RecipeCommentRepository repository;
    private final RecipeRepository recipeRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RecipeCommentResponse> getAll(String search, Pageable pageable) {
        Pageable validated = validate(pageable);
        Page<RecipeComment> page;
        if (isStaff()) {
            page = hasText(search)
                    ? repository.findByDeletedFalseAndContentContainingIgnoreCase(search.trim(), validated)
                    : repository.findByDeletedFalse(validated);
        } else {
            page = hasText(search)
                    ? repository.findByDeletedFalseAndRecipe_RecipeStatusAndContentContainingIgnoreCase(
                            RecipeStatus.PUBLISHED, search.trim(), validated)
                    : repository.findByDeletedFalseAndRecipe_RecipeStatus(RecipeStatus.PUBLISHED, validated);
        }
        return toPageResponse(page);
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeCommentResponse getById(UUID id) {
        RecipeComment entity = findComment(id);
        requireReadable(entity.getRecipe());
        return toResponse(entity);
    }

    @Override
    @Transactional
    public RecipeCommentResponse create(RecipeCommentRequest request) {
        Recipe recipe = recipeRepository.findById(request.getRecipeId())
                .orElseThrow(() -> new AppException(RecipeCommentErrorCode.RECIPE_NOT_FOUND));
        requirePublished(recipe);
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new AppException(RecipeCommentErrorCode.USER_NOT_FOUND));

        RecipeComment entity = new RecipeComment();
        entity.setRecipe(recipe);
        entity.setUser(user);
        entity.setContent(request.getContent().trim());

        UUID parentOwnerId = null;
        if (request.getParentId() != null) {
            RecipeComment parent = repository.findById(request.getParentId())
                    .orElseThrow(() -> new AppException(RecipeCommentErrorCode.PARENT_COMMENT_NOT_FOUND));
            if (parent.isDeleted()) {
                throw new AppException(RecipeCommentErrorCode.COMMENT_ALREADY_DELETED);
            }
            if (parent.getRecipe() == null || !Objects.equals(parent.getRecipe().getId(), recipe.getId())) {
                throw new AppException(RecipeCommentErrorCode.PARENT_RECIPE_MISMATCH);
            }
            entity.setParent(parent);
            parentOwnerId = parent.getUser().getUserId();
        }

        RecipeComment saved = repository.save(entity);

        eventPublisher.publishEvent(new CommentCreatedEvent(
                saved.getId(),
                currentUserId,
                recipe.getId(),
                recipe.getTitle(),
                recipe.getUser().getUserId(),
                parentOwnerId
        ));

        return RecipeCommentMapper.toDTO(saved, 0);
    }

    @Override
    @Transactional
    public RecipeCommentResponse update(UUID id, RecipeCommentUpdateRequest request) {
        RecipeComment existing = findModifiableComment(id);
        existing.setContent(request.getContent().trim());
        return toResponse(repository.save(existing));
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        RecipeComment existing = findModifiableComment(id);
        existing.setDeleted(true);
        repository.save(existing);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RecipeCommentResponse> getByRecipeId(UUID recipeId, String search, Pageable pageable) {
        if (!isStaff()) {
            requirePublished(recipeRepository.findById(recipeId).orElse(null));
        }
        Pageable validated = validate(pageable);
        Page<RecipeComment> page = hasText(search)
                ? repository.searchRootsByRecipeId(recipeId, search.trim(), validated)
                : repository.findVisibleRootsByRecipeId(recipeId, validated);
        return toPageResponse(page);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RecipeCommentResponse> getByUserId(UUID userId, String search, Pageable pageable) {
        Pageable validated = validate(pageable);
        Page<RecipeComment> page;
        if (isStaff()) {
            page = hasText(search)
                    ? repository.findByUser_UserIdAndDeletedFalseAndContentContainingIgnoreCase(userId, search.trim(), validated)
                    : repository.findByUser_UserIdAndDeletedFalse(userId, validated);
        } else {
            page = hasText(search)
                    ? repository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatusAndContentContainingIgnoreCase(
                            userId, RecipeStatus.PUBLISHED, search.trim(), validated)
                    : repository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(userId, RecipeStatus.PUBLISHED, validated);
        }
        return toPageResponse(page);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RecipeCommentResponse> getReplies(UUID parentId, String search, Pageable pageable) {
        if (!isStaff()) {
            repository.findById(parentId).ifPresent(parent -> requireReadable(parent.getRecipe()));
        }
        Pageable validated = validate(pageable);
        Page<RecipeComment> page = hasText(search)
                ? repository.searchRepliesByParentId(parentId, search.trim(), validated)
                : repository.findVisibleRepliesByParentId(parentId, validated);
        return toPageResponse(page);
    }

    /** Staff read every comment; customers and guests only those of PUBLISHED recipes. */
    private static void requireReadable(Recipe recipe) {
        if (!isStaff()) {
            requirePublished(recipe);
        }
    }

    private RecipeComment findComment(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeCommentErrorCode.COMMENT_NOT_FOUND));
    }

    private RecipeComment findModifiableComment(UUID id) {
        RecipeComment comment = findComment(id);
        requireOwnerOrAdmin(comment);
        if (comment.isDeleted()) {
            throw new AppException(RecipeCommentErrorCode.COMMENT_ALREADY_DELETED);
        }
        return comment;
    }

    private void requireOwnerOrAdmin(RecipeComment comment) {
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        boolean owner = comment.getUser() != null && Objects.equals(comment.getUser().getUserId(), currentUserId);
        if (!owner && !isAdmin()) {
            throw new AppException(RecipeCommentErrorCode.COMMENT_ACCESS_DENIED);
        }
    }

    private boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> ROLE_ADMIN.equals(a.getAuthority()));
    }

    private RecipeCommentResponse toResponse(RecipeComment comment) {
        return RecipeCommentMapper.toDTO(comment, replyCounts(List.of(comment.getId())).getOrDefault(comment.getId(), 0L));
    }

    private PageResponse<RecipeCommentResponse> toPageResponse(Page<RecipeComment> page) {
        List<UUID> ids = page.getContent().stream().map(RecipeComment::getId).toList();
        Map<UUID, Long> counts = replyCounts(ids);
        List<RecipeCommentResponse> content = page.getContent().stream()
                .map(c -> RecipeCommentMapper.toDTO(c, counts.getOrDefault(c.getId(), 0L)))
                .toList();

        return PageResponse.<RecipeCommentResponse>builder()
                .content(content)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    private Map<UUID, Long> replyCounts(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return repository.countVisibleReplies(ids).stream()
                .collect(Collectors.toMap(RecipeCommentRepository.ReplyCount::getParentId,
                        RecipeCommentRepository.ReplyCount::getTotal));
    }

    private static Pageable validate(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    // Roles are enforced by SecurityConfig / @PreAuthorize; the recipe status needs the recipe from the database.
    private static boolean isStaff() {
        return SecurityUtils.hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF");
    }

    private static void requirePublished(Recipe recipe) {
        if (recipe == null || recipe.getRecipeStatus() != RecipeStatus.PUBLISHED) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        }
    }
}
