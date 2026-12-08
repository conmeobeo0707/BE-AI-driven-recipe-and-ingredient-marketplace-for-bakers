package com.manhnv.capstonebakerai.allergen.repository;

import com.manhnv.capstonebakerai.allergen.entity.Allergen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AllergenRepository extends JpaRepository<Allergen, UUID> {

    List<Allergen> findAllByOrderByNameAsc();

    List<Allergen> findAllByActiveTrueOrderByNameAsc();

    List<Allergen> findAllByIdIn(Set<UUID> ids);

    List<Allergen> findAllByIdInAndActiveTrue(Set<UUID> ids);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
}