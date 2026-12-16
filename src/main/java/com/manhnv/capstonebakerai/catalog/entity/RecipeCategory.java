package com.manhnv.capstonebakerai.catalog.entity;

import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.Formula;

import java.util.UUID;

@Entity
@Table(name = "recipe_categories")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeCategory {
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
}
