package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.product.dtos.InventoryProduct;
import com.manhnv.capstonebakerai.product.dtos.InventoryUnit;
import com.manhnv.capstonebakerai.warehouse.dto.*;
import com.manhnv.capstonebakerai.warehouse.entity.*;
import com.manhnv.capstonebakerai.warehouse.enums.*;
import com.manhnv.capstonebakerai.warehouse.exception.WarehouseErrorCode;
import com.manhnv.capstonebakerai.warehouse.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service
public class StockInServiceImpl implements StockInService {
    private final StockInNoteRepository notes;
    private final StockInItemRepository items;
    private final StockLotRepository lots;
    private final SupplierRepository suppliers;
    private final WarehouseSupport support;
    private final StockTransactionService stockTransactions;

    public StockInServiceImpl(StockInNoteRepository notes, StockInItemRepository items, StockLotRepository lots,
                              SupplierRepository suppliers, WarehouseSupport support,
                              StockTransactionService stockTransactions) {
        this.notes = notes;
        this.items = items;
        this.lots = lots;
        this.suppliers = suppliers;
        this.support = support;
        this.stockTransactions = stockTransactions;
    }

    @Override @Transactional(readOnly = true)
    public Page<StockInNote> list(NoteStatus status, String keyword, Pageable pageable) {
        WarehouseSupport.requireWarehouseUser();
        if (keyword == null || keyword.isBlank()) return list(status, pageable);
        if (keyword.length() > 100) throw new AppException(WarehouseErrorCode.KEYWORD_TOO_LONG);
        String pattern = "%" + keyword.trim().toLowerCase(java.util.Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        Pageable searchPage = pageable.isPaged()
                ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                    pageable.getSort().and(Sort.by("noteId")))
                : pageable;
        Specification<StockInNote> specification =
                (root, query, cb) -> cb.like(cb.lower(root.get("code")), pattern, '!');
        if (status != null) {
            specification = specification.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        return notes.findAll(specification, searchPage);
    }

    @Override
    public Page<StockInNote> list(NoteStatus status, Pageable pageable) {
        Pageable stablePage = pageable;
        if (pageable.isPaged() && pageable.getSort().getOrderFor("code") == null) {
            stablePage = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                    pageable.getSort().and(Sort.by("code")));
        }
        return status == null ? notes.findAll(stablePage) : notes.findByStatus(status, stablePage);
    }

    @Override @Transactional(readOnly = true)
    public StockInDetailResponse get(UUID noteId) {
        StockInNote stockInNote = notes.findById(noteId)
                .orElseThrow(() -> new AppException(WarehouseErrorCode.STOCK_IN_NOT_FOUND));
        return new StockInDetailResponse(stockInNote, items.findByNoteIdOrderByItemId(noteId));
    }

    @Override @Transactional
    public StockInNote create(StockInCreateRequest request) {
        validateExpiryDates(request.items());
        if (!suppliers.existsById(request.supplierId())) throw new AppException(WarehouseErrorCode.SUPPLIER_NOT_FOUND);
        List<UUID> productIds = request.items().stream().map(StockInItemRequest::productId).distinct().toList();
        Map<UUID, InventoryProduct> productsById = new HashMap<>();
        support.lockProducts(productIds).forEach(product -> productsById.put(product.productId(), product));
        BigDecimal totalAmount = BigDecimal.ZERO;
        List<StockInItem> pendingItems = new ArrayList<>();
        StockInNote stockInNote = new StockInNote();
        stockInNote.setCode(WarehouseSupport.code("SIN"));
        stockInNote.setSupplierId(request.supplierId());
        stockInNote.setReceiptDate(resolveReceiptDate(request.receiptDate(), null));
        stockInNote.setNote(request.note());
        for (StockInItemRequest itemRequest : request.items()) {
            InventoryProduct inventoryProduct = productsById.get(itemRequest.productId());
            if (inventoryProduct == null) throw new AppException(WarehouseErrorCode.PRODUCT_NOT_FOUND);
            InventoryUnit inventoryUnit = support.unit(itemRequest.productId(), itemRequest.unitId());
            BigDecimal lineTotal = WarehouseSupport.money(itemRequest.quantity().multiply(itemRequest.unitPrice()));
            if (lineTotal.precision() - lineTotal.scale() > 13) throw new AppException(WarehouseErrorCode.AMOUNT_OUT_OF_RANGE);
            totalAmount = totalAmount.add(lineTotal);
            StockInItem stockInItem = new StockInItem();
            stockInItem.setProductId(inventoryProduct.productId());
            stockInItem.setUnitId(inventoryUnit.unitId());
            stockInItem.setQuantity(itemRequest.quantity());
            stockInItem.setConversionFactor(inventoryUnit.conversionFactor());
            stockInItem.setUnitPrice(itemRequest.unitPrice());
            stockInItem.setTotalPrice(lineTotal);
            stockInItem.setExpiryDate(itemRequest.expiryDate());
            pendingItems.add(stockInItem);
        }
        totalAmount = WarehouseSupport.money(totalAmount);
        BigDecimal paidAmount = request.paidAmount() == null ? BigDecimal.ZERO : WarehouseSupport.money(request.paidAmount());
        if (paidAmount.compareTo(totalAmount) > 0) throw new AppException(WarehouseErrorCode.STOCK_IN_PAID_EXCEEDS_TOTAL);
        stockInNote.setTotalAmount(totalAmount);
        stockInNote.setPaidAmount(paidAmount);
        stockInNote.setDebtAmount(totalAmount.subtract(paidAmount));
        stockInNote.setPaymentStatus(paidAmount.signum() == 0 ? PaymentStatus.UNPAID : paidAmount.compareTo(totalAmount) == 0 ? PaymentStatus.PAID : PaymentStatus.PARTIAL);
        stockInNote.setStatus(NoteStatus.PENDING);
        StockInNote savedNote = notes.save(stockInNote);
        pendingItems.forEach(stockInItem -> stockInItem.setNoteId(savedNote.getNoteId()));
        items.saveAll(pendingItems);
        return savedNote;
    }

    @Override @Transactional
    public StockInDetailResponse update(UUID noteId, StockInUpdateRequest request) {
        StockInNote stockInNote = notes.lockById(noteId)
                .orElseThrow(() -> new AppException(WarehouseErrorCode.STOCK_IN_NOT_FOUND));
        if (stockInNote.getStatus() != NoteStatus.PENDING) {
            throw WarehouseSupport.error(WarehouseErrorCode.STOCK_IN_NOT_PENDING, Map.of("currentStatus", stockInNote.getStatus()));
        }
        if (!suppliers.existsById(request.supplierId())) {
            throw new AppException(WarehouseErrorCode.SUPPLIER_NOT_FOUND);
        }

        validateExpiryDates(request.items());
        List<UUID> productIds = request.items().stream()
                .map(StockInItemRequest::productId)
                .distinct()
                .sorted()
                .toList();
        support.lockProducts(productIds);

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<StockInItem> replacementItems = new ArrayList<>();
        for (StockInItemRequest itemRequest : request.items()) {
            InventoryUnit inventoryUnit = support.unit(itemRequest.productId(), itemRequest.unitId());
            BigDecimal lineTotal = WarehouseSupport.money(itemRequest.quantity().multiply(itemRequest.unitPrice()));
            if (lineTotal.precision() - lineTotal.scale() > 13) {
                throw new AppException(WarehouseErrorCode.AMOUNT_OUT_OF_RANGE);
            }
            totalAmount = totalAmount.add(lineTotal);

            StockInItem stockInItem = new StockInItem();
            stockInItem.setNoteId(noteId);
            stockInItem.setProductId(itemRequest.productId());
            stockInItem.setUnitId(inventoryUnit.unitId());
            stockInItem.setQuantity(itemRequest.quantity());
            stockInItem.setConversionFactor(inventoryUnit.conversionFactor());
            stockInItem.setUnitPrice(itemRequest.unitPrice());
            stockInItem.setTotalPrice(lineTotal);
            stockInItem.setExpiryDate(itemRequest.expiryDate());
            replacementItems.add(stockInItem);
        }

        totalAmount = WarehouseSupport.money(totalAmount);
        BigDecimal paidAmount = request.paidAmount() == null
                ? BigDecimal.ZERO : WarehouseSupport.money(request.paidAmount());
        if (paidAmount.compareTo(totalAmount) > 0) {
            throw new AppException(WarehouseErrorCode.STOCK_IN_PAID_EXCEEDS_TOTAL);
        }

        stockInNote.setSupplierId(request.supplierId());
        stockInNote.setReceiptDate(resolveReceiptDate(request.receiptDate(), stockInNote.getReceiptDate()));
        stockInNote.setNote(request.note());
        stockInNote.setTotalAmount(totalAmount);
        stockInNote.setPaidAmount(paidAmount);
        stockInNote.setDebtAmount(totalAmount.subtract(paidAmount));
        stockInNote.setPaymentStatus(paidAmount.signum() == 0 ? PaymentStatus.UNPAID
                : paidAmount.compareTo(totalAmount) == 0 ? PaymentStatus.PAID : PaymentStatus.PARTIAL);
        stockInNote.setUpdatedAt(VnTime.nowUtc());

        List<StockInItem> existingItems = items.findByNoteIdOrderByItemId(noteId);
        items.deleteAll(existingItems);
        items.saveAll(replacementItems);
        StockInNote updatedNote = notes.save(stockInNote);
        return new StockInDetailResponse(updatedNote, items.findByNoteIdOrderByItemId(noteId));
    }

    private void validateExpiryDates(List<StockInItemRequest> requestItems) {
        LocalDate today = VnTime.today();
        for (StockInItemRequest item : requestItems) {
            if (item.expiryDate() == null) {
                throw new AppException(WarehouseErrorCode.STOCK_IN_EXPIRY_DATE_REQUIRED);
            }
            if (item.expiryDate().isBefore(today)) {
                throw new AppException(WarehouseErrorCode.STOCK_IN_EXPIRY_DATE_PAST);
            }
        }
    }

    private LocalDateTime resolveReceiptDate(LocalDateTime requested, LocalDateTime existing) {
        LocalDateTime now = VnTime.nowVn();
        if (requested == null) return existing == null ? now : existing;
        if (requested.isAfter(now)) throw new AppException(WarehouseErrorCode.STOCK_IN_DATE_IN_FUTURE);
        return requested;
    }

    @Override @Transactional
    public StockInNote complete(UUID noteId) {
        StockInNote stockInNote = notes.lockById(noteId)
                .orElseThrow(() -> new AppException(WarehouseErrorCode.STOCK_IN_NOT_FOUND));
        if (stockInNote.getStatus() != NoteStatus.PENDING) throw WarehouseSupport.error(WarehouseErrorCode.STOCK_IN_NOT_PENDING, Map.of("currentStatus", stockInNote.getStatus()));
        List<StockInItem> stockInItems = items.findByNoteIdOrderByItemId(noteId);
        if (stockInItems.stream().anyMatch(stockInItem -> stockInItem.getExpiryDate() == null)) {
            throw new AppException(WarehouseErrorCode.STOCK_IN_EXPIRY_DATE_REQUIRED);
        }
        LocalDate today = VnTime.today();
        if (stockInItems.stream().anyMatch(stockInItem -> stockInItem.getExpiryDate().isBefore(today))) {
            throw new AppException(WarehouseErrorCode.STOCK_IN_EXPIRY_DATE_PAST);
        }
        List<UUID> productIds = stockInItems.stream().map(StockInItem::getProductId).distinct().toList();
        support.lockProducts(productIds);
        Map<UUID, BigDecimal> stockDeltas = new HashMap<>();
        for (StockInItem stockInItem : stockInItems) {
            BigDecimal baseQuantity = stockInItem.getQuantity().multiply(stockInItem.getConversionFactor()).setScale(2, java.math.RoundingMode.HALF_UP);
            if (baseQuantity.signum() <= 0 || baseQuantity.precision() - baseQuantity.scale() > 8) throw new AppException(WarehouseErrorCode.QUANTITY_OUT_OF_RANGE);
            BigDecimal baseUnitCost = WarehouseSupport.money(stockInItem.getUnitPrice().divide(stockInItem.getConversionFactor(), 8, java.math.RoundingMode.HALF_UP));
            StockLot stockLot = new StockLot();
            stockLot.setProductId(stockInItem.getProductId());
            stockLot.setStockInNoteId(noteId);
            stockLot.setLotCode("LOT-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT));
            stockLot.setInitialQuantity(baseQuantity);
            stockLot.setCurrentQuantity(baseQuantity);
            stockLot.setUnitCost(baseUnitCost);
            stockLot.setExpiryDate(stockInItem.getExpiryDate());
            stockLot.setStatus(stockInItem.getExpiryDate() != null && stockInItem.getExpiryDate().isBefore(today) ? LotStatus.EXPIRED : LotStatus.STORAGE);
            StockLot savedLot = lots.save(stockLot);
            stockTransactions.record(savedLot.getLotId(), savedLot.getProductId(), StockTransactionType.STOCK_IN,
                    baseQuantity, savedLot.getCurrentQuantity(), StockTransactionRefType.STOCK_IN_NOTE, noteId);
            stockDeltas.merge(stockInItem.getProductId(), baseQuantity, BigDecimal::add);
        }
        support.adjustStock(stockDeltas);
        stockInNote.setStatus(NoteStatus.COMPLETED);
        stockInNote.setUpdatedAt(VnTime.nowUtc());
        support.refreshProductStatuses(productIds);
        return notes.save(stockInNote);
    }

    @Override @Transactional
    public StockInNote cancel(UUID noteId) {
        StockInNote stockInNote = notes.lockById(noteId)
                .orElseThrow(() -> new AppException(WarehouseErrorCode.STOCK_IN_NOT_FOUND));
        if (stockInNote.getStatus() != NoteStatus.PENDING) throw WarehouseSupport.error(WarehouseErrorCode.STOCK_IN_NOT_PENDING, Map.of("currentStatus", stockInNote.getStatus()));
        stockInNote.setStatus(NoteStatus.CANCELLED);
        stockInNote.setUpdatedAt(VnTime.nowUtc());
        return notes.save(stockInNote);
    }

    @Override @Transactional(readOnly = true)
    public StockInStatusSummaryResponse getStatusSummary() {
        long totalNotes = notes.count();
        long pending = notes.countByStatus(NoteStatus.PENDING);
        long cancelled = notes.countByStatus(NoteStatus.CANCELLED);
        BigDecimal totalDebt = notes.sumDebtAmountExcludingStatus(NoteStatus.CANCELLED);
        return new StockInStatusSummaryResponse(totalNotes, pending, totalDebt, cancelled);
    }
}
