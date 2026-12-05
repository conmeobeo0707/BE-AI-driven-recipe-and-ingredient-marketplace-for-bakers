package com.manhnv.capstonebakerai.media.repository;

import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MediaRepository extends JpaRepository<Media, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Media m where m.url = :url")
    Optional<Media> findByUrlForUpdate(@Param("url") String url);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Media m where m.id = :id")
    Optional<Media> findByIdForUpdate(@Param("id") UUID id);

    @Query("select case when count(p) > 0 then true else false end from Product p where p.imgUrl = :url")
    boolean isReferencedByProduct(@Param("url") String url);

    @Query("""
        SELECT m.id FROM Media m
        WHERE m.status = :deleting
           OR (m.status = :temp AND m.tempSince < :before)
        """)
    List<UUID> findCleanupIds(@Param("temp") MediaStatus temp,
                              @Param("deleting") MediaStatus deleting,
                              @Param("before") Instant before,
                              Pageable pageable);

    @Query("SELECT m.id FROM Media m WHERE m.status = :status")
    List<UUID> findIdsByStatus(@Param("status") MediaStatus status, Pageable pageable);
}
