package com.manhnv.capstonebakerai.cart.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

public record RemoveCartItemsRequest(
        @Schema(description = "Danh sách itemId cần xóa. Bỏ trống (hoặc không gửi body) để xóa toàn bộ giỏ. "
                + "itemId không thuộc giỏ của người dùng sẽ bị bỏ qua.")
        List<UUID> itemIds
) {
}
