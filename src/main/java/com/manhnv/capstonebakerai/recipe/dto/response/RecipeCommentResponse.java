package com.manhnv.capstonebakerai.recipe.dto.response;

import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeCommentResponse {
    private UUID id;
    private UUID recipeId;
    private UUID userId;
    private UserSummaryResponse user;
    private String content;
    private UUID parentId;
    private boolean deleted;
    private long replyCount;
    private Instant createdAt;
    private Instant updatedAt;
}
