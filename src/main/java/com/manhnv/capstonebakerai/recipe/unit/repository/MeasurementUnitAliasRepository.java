package com.manhnv.capstonebakerai.recipe.unit.repository;

import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnitAlias;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MeasurementUnitAliasRepository extends JpaRepository<MeasurementUnitAlias, UUID> {

    @EntityGraph(attributePaths = "unit")
    Optional<MeasurementUnitAlias> findByNormalizedAlias(String normalizedAlias);

    @EntityGraph(attributePaths = "unit")
    List<MeasurementUnitAlias> findAllByNormalizedAliasIn(Collection<String> normalizedAliases);

    Optional<MeasurementUnitAlias> findByIdAndUnit_Id(UUID id, UUID unitId);

    List<MeasurementUnitAlias> findAllByUnit_IdOrderByAliasAsc(UUID unitId);

    @Override
    @EntityGraph(attributePaths = "unit")
    List<MeasurementUnitAlias> findAll();

    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(39, 2)", nativeQuery = true)
    Integer lockNameRegistry();
}
