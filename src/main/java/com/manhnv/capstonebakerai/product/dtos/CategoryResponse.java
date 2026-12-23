package com.manhnv.capstonebakerai.product.dtos;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import tools.jackson.databind.annotation.JsonSerialize;
import java.time.LocalDateTime;
import java.util.UUID;
public record CategoryResponse(UUID productCategoryId, String categoryName, @JsonSerialize(converter = VnTime.UtcToVn.class) LocalDateTime createdAt) { }
