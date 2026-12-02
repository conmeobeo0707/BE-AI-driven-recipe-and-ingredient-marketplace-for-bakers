package com.manhnv.capstonebakerai.recipe.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeCommentRequest {
    @NotNull(message = "recipeId is required")
    private UUID recipeId;
    @NotBlank(message = "content must not be blank")
    @Size(max = 255, message = "content must be at most 255 characters")
    private String content;
    private UUID parentId;
}
