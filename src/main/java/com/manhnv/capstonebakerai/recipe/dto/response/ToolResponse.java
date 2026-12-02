package com.manhnv.capstonebakerai.recipe.dto.response;

import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import lombok.*;

import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolResponse {
    private UUID id;
    private String name;
    private CatalogStatus status;
    private Long usageCount;
}
