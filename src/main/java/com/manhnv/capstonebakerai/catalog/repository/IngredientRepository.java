package com.manhnv.capstonebakerai.catalog.repository;

import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IngredientRepository extends JpaRepository<Ingredient, UUID> {

    Page<Ingredient> findByStatus(CatalogStatus status, Pageable pageable);

    Page<Ingredient> findByStatusAndNameContainingIgnoreCase(CatalogStatus status, String name, Pageable pageable);

    // namePattern is a lower-case LIKE pattern with \ escaping, "%" for no name filter.
    @Query("SELECT i FROM Ingredient i WHERE i.status = :status AND lower(i.name) LIKE :namePattern ESCAPE '\\' "
            + "AND EXISTS (SELECT 1 FROM IngredientAllergen ia WHERE ia.ingredientId = i.id AND ia.allergenId = :allergenId)")
    Page<Ingredient> findByStatusAndAllergen(@Param("status") CatalogStatus status,
                                             @Param("namePattern") String namePattern,
                                             @Param("allergenId") UUID allergenId,
                                             Pageable pageable);

    @Query("SELECT i FROM Ingredient i WHERE i.status = :status AND lower(i.name) LIKE :namePattern ESCAPE '\\' "
            + "AND NOT EXISTS (SELECT 1 FROM IngredientAllergen ia WHERE ia.ingredientId = i.id)")
    Page<Ingredient> findByStatusWithoutAllergens(@Param("status") CatalogStatus status,
                                                  @Param("namePattern") String namePattern,
                                                  Pageable pageable);

    @Query("SELECT i FROM Ingredient i WHERE i.status = :status AND lower(i.name) LIKE :namePattern ESCAPE '\\' "
            + "AND i.vegetarianStatus = :vegetarianStatus")
    Page<Ingredient> findByStatusAndVegetarianStatus(@Param("status") CatalogStatus status,
                                                     @Param("namePattern") String namePattern,
                                                     @Param("vegetarianStatus") VegetarianStatus vegetarianStatus,
                                                     Pageable pageable);
    List<Ingredient> findAllByOrderByNameAscIdAsc();

    List<Ingredient> findAllByStatusOrderByNameAscIdAsc(CatalogStatus status);

    // JPQL, not a native SELECT *: the @Formula field nameSortKey is not a table column.
    @Query("SELECT i FROM Ingredient i WHERE lower(trim(i.name)) = lower(trim(:name))")
    Optional<Ingredient> findByNormalizedName(@Param("name") String name);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM ingredients WHERE lower(btrim(name)) = lower(btrim(:name)) AND id <> :id)",
            nativeQuery = true)
    boolean existsByNormalizedNameAndIdNot(@Param("name") String name, @Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO ingredients (id, name, status) VALUES (gen_random_uuid(), btrim(:name), 'AI_GENERATED') "
            + "ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertAiGeneratedIfAbsent(@Param("name") String name);
}
