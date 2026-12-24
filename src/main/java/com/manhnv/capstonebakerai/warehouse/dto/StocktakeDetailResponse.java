package com.manhnv.capstonebakerai.warehouse.dto;
import java.util.List;
import java.util.UUID;
public record StocktakeDetailResponse(StocktakeNoteResponse note, List<ProductLots> products, String pendingDisposalCode) {
    public record ProductLots(UUID productId, List<StocktakeItemResponse> lots) { }
}
