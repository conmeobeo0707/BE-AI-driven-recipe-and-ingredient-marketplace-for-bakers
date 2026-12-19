package com.manhnv.capstonebakerai.catalog.repository;

import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ToolRepository extends JpaRepository<Tool, UUID> {

    Page<Tool> findByStatus(CatalogStatus status, Pageable pageable);

    Page<Tool> findByStatusAndNameContainingIgnoreCase(CatalogStatus status, String name, Pageable pageable);

    List<Tool> findAllByOrderByNameAscIdAsc();

    List<Tool> findAllByStatusOrderByNameAscIdAsc(CatalogStatus status);

    // JPQL, not a native SELECT *: the @Formula field nameSortKey is not a table column.
    @Query("SELECT t FROM Tool t WHERE lower(trim(t.name)) = lower(trim(:name))")
    Optional<Tool> findByNormalizedName(@Param("name") String name);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM tools WHERE lower(btrim(name)) = lower(btrim(:name)) AND id <> :id)",
            nativeQuery = true)
    boolean existsByNormalizedNameAndIdNot(@Param("name") String name, @Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO tools (id, name, status) VALUES (gen_random_uuid(), btrim(:name), 'AI_GENERATED') "
            + "ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertAiGeneratedIfAbsent(@Param("name") String name);
}
