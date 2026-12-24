package com.manhnv.capstonebakerai.videoextraction.repository;

import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecipeVideoExtractionJobRepository extends JpaRepository<RecipeVideoExtractionJob, UUID> {

    Optional<RecipeVideoExtractionJob> findByActiveKey(String activeKey);

    Optional<RecipeVideoExtractionJob> findByIdAndUserId(UUID id, UUID userId);

    Optional<RecipeVideoExtractionJob> findFirstByRecipeId(UUID recipeId);

    @Modifying
    @Query("update RecipeVideoExtractionJob j set j.quality = null where j.recipeId = :recipeId")
    int clearQualityByRecipeId(@Param("recipeId") UUID recipeId);

    @Query("""
            select j.id from RecipeVideoExtractionJob j
            where j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.PENDING
              and j.createdAt < :before
            """)
    List<UUID> findPendingIdsCreatedBefore(@Param("before") LocalDateTime before);

    /** Jobs that started before the start time was stored are counted from their creation. */
    @Query("""
            select j.id from RecipeVideoExtractionJob j
            where j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.PROCESSING
              and coalesce(j.startedAt, j.createdAt) < :before
            """)
    List<UUID> findProcessingIdsStartedBefore(@Param("before") LocalDateTime before);

    boolean existsByIdAndStatus(UUID id, RecipeVideoExtractionJobStatus status);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update RecipeVideoExtractionJob j
            set j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.PROCESSING,
                j.startedAt = :now
            where j.id = :id
              and j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.PENDING
            """)
    int markProcessing(@Param("id") UUID id, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update RecipeVideoExtractionJob j
            set j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.SUCCEEDED,
                j.recipeId = :recipeId,
                j.quality = :quality,
                j.finishedAt = :now
            where j.id = :id
              and j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.PROCESSING
            """)
    int markSucceeded(@Param("id") UUID id, @Param("recipeId") UUID recipeId,
                      @Param("quality") String quality, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update RecipeVideoExtractionJob j
            set j.status = com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus.FAILED,
                j.activeKey = null,
                j.errorCode = :errorCode,
                j.errorMessage = :errorMessage,
                j.finishedAt = :now
            where j.id = :id
              and j.status in :from
            """)
    int markFailed(@Param("id") UUID id, @Param("from") Collection<RecipeVideoExtractionJobStatus> from,
                   @Param("errorCode") String errorCode, @Param("errorMessage") String errorMessage, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RecipeVideoExtractionJob j set j.activeKey = null where j.id = :id")
    int releaseActiveKey(@Param("id") UUID id);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RecipeVideoExtractionJob j set j.aiUsageId = :aiUsageId where j.id = :id")
    int attachAiUsage(@Param("id") UUID id, @Param("aiUsageId") UUID aiUsageId);
}
