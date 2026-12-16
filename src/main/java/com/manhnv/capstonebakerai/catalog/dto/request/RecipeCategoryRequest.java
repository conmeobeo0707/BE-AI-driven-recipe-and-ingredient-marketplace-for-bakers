package com.manhnv.capstonebakerai.catalog.dto.request;

import lombok.*;
import jakarta.validation.constraints.NotNull;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeCategoryRequest {
    @NotNull(message = "name is required")
    private String name;
}
