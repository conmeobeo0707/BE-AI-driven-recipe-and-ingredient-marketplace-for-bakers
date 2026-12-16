package com.manhnv.capstonebakerai.recipe.dto.response;

import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeRatingResponse {
    private UUID id;
    private UUID recipeId;
    /** Id of the customer row (not users.id); kept for existing clients. */
    private UUID customerId;
    /** users.id of the rater. */
    private UUID userId;
    /** Rater's name/avatar; null if the user could not be resolved. */
    private UserSummaryResponse user;
    private Integer score;
    private LocalDateTime createdAt;
}
