package com.manhnv.capstonebakerai.catalog.dto.response;

import lombok.*;

import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeCategoryResponse {
    private UUID id;
    private String name;
}