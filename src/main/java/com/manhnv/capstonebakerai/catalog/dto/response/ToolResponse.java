package com.manhnv.capstonebakerai.catalog.dto.response;

import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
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
