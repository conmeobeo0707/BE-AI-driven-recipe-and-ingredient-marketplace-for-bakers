package com.manhnv.capstonebakerai.videorender.repository;

import com.manhnv.capstonebakerai.videorender.entity.VideoActionClip;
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

public interface VideoActionClipRepository extends JpaRepository<VideoActionClip, UUID> {
    Optional<VideoActionClip> findByActionCodeAndVariant(String actionCode, int variant);

    List<VideoActionClip> findAllByActionCodeIn(Collection<String> actionCodes);

    List<VideoActionClip> findAllByStatus(String status);

    List<VideoActionClip> findAllByOrderByActionCodeAscVariantAsc();

    /** Takes a finished clip for regeneration; 0 when it is already being generated (or doesn't exist). */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update VideoActionClip c set c.status = 'PENDING', c.generationId = null, c.updatedAt = :now "
            + "where c.id = :id and c.status <> 'PENDING'")
    int claimForRegeneration(@Param("id") UUID id, @Param("now") Instant now);

    /** Deletes a finished clip; 0 when it is being generated (or doesn't exist). */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("delete from VideoActionClip c where c.id = :id and c.status <> 'PENDING'")
    int deleteUnlessPending(@Param("id") UUID id);

    /** One row (code, base prompt) per action code in the library. */
    @Query("select c.actionCode, min(c.basePrompt) from VideoActionClip c group by c.actionCode")
    List<Object[]> findActionPrompts();
}
