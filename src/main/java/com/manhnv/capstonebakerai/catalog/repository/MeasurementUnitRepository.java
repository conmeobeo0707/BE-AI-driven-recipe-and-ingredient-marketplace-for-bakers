package com.manhnv.capstonebakerai.catalog.repository;

import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MeasurementUnitRepository extends JpaRepository<MeasurementUnit, UUID> {

    Page<MeasurementUnit> findByStatus(CatalogStatus status, Pageable pageable);

    Page<MeasurementUnit> findByStatusAndNameContainingIgnoreCase(CatalogStatus status, String name, Pageable pageable);

    List<MeasurementUnit> findAllByOrderByNameAscIdAsc();

    List<MeasurementUnit> findAllByStatusOrderByNameAscIdAsc(CatalogStatus status);

    // JPQL, not a native SELECT *: the @Formula field nameSortKey is not a table column.
    @Query("SELECT u FROM MeasurementUnit u WHERE lower(trim(u.name)) = lower(trim(:name))")
    Optional<MeasurementUnit> findByNormalizedName(@Param("name") String name);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM measurement_units WHERE lower(btrim(name)) = lower(btrim(:name)) AND id <> :id)",
            nativeQuery = true)
    boolean existsByNormalizedNameAndIdNot(@Param("name") String name, @Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO measurement_units (id, name, status, created_at) "
            + "VALUES (gen_random_uuid(), btrim(:name), 'AI_GENERATED', now()) ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertAiGeneratedIfAbsent(@Param("name") String name);
}
