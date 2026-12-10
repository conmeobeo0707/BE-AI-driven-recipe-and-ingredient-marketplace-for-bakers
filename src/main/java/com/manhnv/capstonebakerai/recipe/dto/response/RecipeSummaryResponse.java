package com.manhnv.capstonebakerai.recipe.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeSummaryResponse {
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
    private long stepCount;
    // True when the recipe contains an allergen the signed-in customer declared.
    private boolean containsMyAllergens;
    // Vegetarian status from the ingredients (see RecipeResponse); set by recipe search.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private VegetarianStatus vegetarianStatus;
}
