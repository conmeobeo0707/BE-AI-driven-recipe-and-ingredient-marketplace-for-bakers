package com.manhnv.capstonebakerai.allergen.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Which allergens a catalog ingredient contains. A recipe's allergens are derived from these
// links through its ingredients, so they are never stored on the recipe itself.
@Entity
@Table(name = "ingredient_allergens")
@IdClass(IngredientAllergenId.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IngredientAllergen {

    @Id
    @Column(name = "ingredient_id")
    private UUID ingredientId;

    @Id
    @Column(name = "allergen_id")
    private UUID allergenId;
}
