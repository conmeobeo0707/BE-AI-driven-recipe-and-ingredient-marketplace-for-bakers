package com.manhnv.capstonebakerai.catalog.entity;

import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.ColumnDefault;

import java.util.UUID;

@Entity
@Table(name = "ingredients")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Ingredient {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "name", nullable = false)
    private String name;

    // name in Vietnamese alphabetical order, computed by the database; lists sort on it instead of name.
    @Formula(VietnameseOrder.SQL_NAME_SORT_KEY)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private String nameSortKey;

    @Enumerated(EnumType.STRING)
    @ColumnDefault("'PUBLISHED'")
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private CatalogStatus status = CatalogStatus.PUBLISHED;

    // Set by Baker Staff; UNKNOWN until tagged (a recipe with an UNKNOWN ingredient is not vegetarian).
    @Enumerated(EnumType.STRING)
    @ColumnDefault("'UNKNOWN'")
    @Column(name = "vegetarian_status", nullable = false, length = 20)
    @Builder.Default
    private VegetarianStatus vegetarianStatus = VegetarianStatus.UNKNOWN;
}
