package com.manhnv.capstonebakerai.recipe.dto.response;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import lombok.*;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeResponse {
    private UUID id;
    private UUID userId;
    private UserSummaryResponse user;
    private UUID categoryId;
    private String title;
    private String description;
    private UUID videoId;
    private String videoUrl;
    private List<UUID> imageIds;
    private List<String> imageUrls;
    private DifficultyEnum difficulty;
    private Integer prepTimeMinutes;
    private Integer cookTimeMinutes;
    private Integer servings;
    private BigDecimal averageRating;
    private RecipeStatus recipeStatus;
    private LocalDateTime createdAt;
    private LocalDateTime publishedAt;
    private Long viewCount;
    private Long bookmarkCount;
    private Long ratingCount;

    private List<RecipeToolItemResponse> tools;
    private List<RecipeIngredientItemResponse> ingredients;
    private List<RecipeStepResponse> steps;

    // Allergens of the recipe's ingredients, sorted by name.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<AllergenResponse> allergens;
    // The part of allergens the signed-in customer declared; empty for anyone else.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<AllergenResponse> myAllergenWarnings;
    // VEGETARIAN (eggs and milk allowed) only when every ingredient is tagged VEGETARIAN;
    // NON_VEGETARIAN when one ingredient is; otherwise UNKNOWN.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private VegetarianStatus vegetarianStatus;
}
