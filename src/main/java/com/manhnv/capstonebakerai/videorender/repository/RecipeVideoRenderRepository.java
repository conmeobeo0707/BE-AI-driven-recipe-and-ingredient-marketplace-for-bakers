package com.manhnv.capstonebakerai.videorender.repository;

import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecipeVideoRenderRepository extends JpaRepository<RecipeVideoRender, UUID> {
    Optional<RecipeVideoRender> findByRenderId(String renderId);

    boolean existsByRecipeIdAndStatusIn(UUID recipeId, Collection<String> statuses);

    boolean existsByStatusIn(Collection<String> statuses);

    Optional<RecipeVideoRender> findFirstByRecipeIdAndStatusIn(UUID recipeId, Collection<String> statuses);

    Optional<RecipeVideoRender> findFirstByRecipeIdOrderByCreatedAtDesc(UUID recipeId);

    List<RecipeVideoRender> findAllByStatus(String status);

    List<RecipeVideoRender> findAllByStatusAndCreatedAtBefore(String status, Instant before);

    List<RecipeVideoRender> findAllByStatusAndProcessingStartedAtBefore(String status, Instant before);

    /** PROCESSING renders saved before processing_started_at existed get their time limit counted from now. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update RecipeVideoRender x set x.processingStartedAt = :now "
            + "where x.status = 'PROCESSING' and x.processingStartedAt is null")
    int startUntimedProcessing(@Param("now") Instant now);

    boolean existsByIdAndStatus(UUID id, String status);

    /** PLANNING to GENERATING_CLIPS; 0 when the render was cancelled meanwhile. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update RecipeVideoRender x set x.status = 'GENERATING_CLIPS', x.designJson = :designJson "
            + "where x.id = :id and x.status = 'PLANNING'")
    int finishPlanning(@Param("id") UUID id, @Param("designJson") String designJson);

    /** PLANNING to FAILED; 0 when the render is no longer being planned. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update RecipeVideoRender x set x.status = 'FAILED', x.errorCode = :errorCode, x.errorMessage = :error, "
            + "x.completedAt = :completedAt where x.id = :id and x.status = 'PLANNING'")
    int failPlanning(@Param("id") UUID id, @Param("errorCode") String errorCode, @Param("error") String error,
                     @Param("completedAt") Instant completedAt);

    /** PROCESSING to FAILED; 0 when the render finished, failed or was cancelled meanwhile. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update RecipeVideoRender x set x.status = 'FAILED', x.errorCode = :errorCode, x.errorMessage = :error, "
            + "x.completedAt = :completedAt where x.id = :id and x.status = 'PROCESSING'")
    int failProcessing(@Param("id") UUID id, @Param("errorCode") String errorCode, @Param("error") String error,
                       @Param("completedAt") Instant completedAt);

    @Modifying
    @Query("delete from RecipeVideoRender x where x.recipeId = :recipeId")
    int deleteByRecipeId(@Param("recipeId") UUID recipeId);
}
