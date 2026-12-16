package com.manhnv.capstonebakerai.allergen.entity;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class IngredientAllergenId implements Serializable {
    private UUID ingredientId;
    private UUID allergenId;
}
