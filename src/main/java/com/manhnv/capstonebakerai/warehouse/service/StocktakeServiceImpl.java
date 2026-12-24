package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.warehouse.dto.*;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.warehouse.entity.*;
import com.manhnv.capstonebakerai.warehouse.enums.*;
import com.manhnv.capstonebakerai.warehouse.exception.WarehouseErrorCode;
import com.manhnv.capstonebakerai.warehouse.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service
public class StocktakeServiceImpl implements StocktakeService {
    private final StocktakeNoteRepository notes;
    private final StocktakeItemRepository items;
    private final StockLotRepository lots;
    private final WarehouseSupport support;
    private final StockOutNoteRepository stockOutNotes;
    private final UserRepository users;
    private final StockTransactionService stockTransactions;

    public StocktakeServiceImpl(StocktakeNoteRepository notes, StocktakeItemRepository items, StockLotRepository lots,
                                WarehouseSupport support, StockOutNoteRepository stockOutNotes,
                                UserRepository users, StockTransactionService stockTransactions) {
        this.notes = notes; this.items = items; this.lots = lots; this.support = support;
        this.stockOutNotes = stockOutNotes; this.users = users;
        this.stockTransactions = stockTransactions;
    }

    @Override @Transactional(readOnly = true)
    public Page<StocktakeNoteResponse> list(StocktakeStatus status, String keyword, Pageable pageable) {
        WarehouseSupport.requireWarehouseUser();
        String searchTerm = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        if (searchTerm.length() > 100) throw new AppException(WarehouseErrorCode.KEYWORD_TOO_LONG);
        String pattern = searchTerm.isEmpty() ? "%"
                : "%" + searchTerm.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        Pageable stablePage = pageable;
        if (pageable.isPaged() && pageable.getSort().getOrderFor("noteId") == null) {
            stablePage = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                    pageable.getSort().and(Sort.by("noteId")));
        }
        Page<StocktakeNote> page = notes.findVisible(WarehouseSupport.hasRole("MANAGER"), SecurityUtils.getCurrentUserId(),
                status == null ? "" : status.name(), pattern, stablePage);
        Map<UUID, String> names = userNames(page.getContent());
        return page.map(note -> StocktakeNoteResponse.of(note, names));
    }

    @Override @Transactional(readOnly = true)
    public StocktakeDetailResponse get(UUID noteId) {
        StocktakeNote stocktakeNote = notes.findById(noteId).orElseThrow(() -> new AppException(WarehouseErrorCode.STOCKTAKE_NOT_FOUND));
        if (!WarehouseSupport.hasRole("MANAGER")) requireAssignee(stocktakeNote);
        return detail(stocktakeNote, items.findByNoteIdOrderByItemId(noteId));
    }

    @Override @Transactional
    public StocktakeDetailResponse create(StocktakeCreateRequest request) {
        WarehouseSupport.requireRole("MANAGER");
        if (request.handleBy() != null) validateStaff(request.handleBy());
        List<UUID> productIds = request.productIds().stream().distinct().sorted().toList();
        if (productIds.size() != request.productIds().size()) throw new AppException(WarehouseErrorCode.STOCKTAKE_PRODUCT_DUPLICATE);
        var lockedProducts = support.lockProducts(productIds);
        List<StockLot> foundLots = lots.findCountableLots(productIds, List.of(LotStatus.STORAGE, LotStatus.EXPIRED));
        Map<UUID, List<StockLot>> lotsByProduct = new HashMap<>();
        foundLots.forEach(stockLot -> lotsByProduct.computeIfAbsent(stockLot.getProductId(), productId -> new ArrayList<>()).add(stockLot));
        for (UUID productId : productIds) {
            if (!lotsByProduct.containsKey(productId)) {
                var product = lockedProducts.stream().filter(p -> p.productId().equals(productId)).findFirst().orElse(null);
                throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_PRODUCT_NO_LOTS, WarehouseSupport.productData(productId, product));
            }
        }
        List<UUID> lotIds = foundLots.stream().map(StockLot::getLotId).toList();
        if (lots.hasActiveReservations(lotIds, StockReservationStatus.ACTIVE, VnTime.nowUtc())) {
            throw new AppException(WarehouseErrorCode.LOT_HAS_ACTIVE_RESERVATION);
        }
        if (lots.hasApprovedDisposal(lotIds)) {
            throw new AppException(WarehouseErrorCode.LOT_HELD_FOR_DISPOSAL);
        }
        List<StockLot> lockedLots = lots.lockByLotIds(lotIds);
        support.ensureLotsNotInDraftStocktake(lotIds);
        StocktakeNote stocktakeNote = new StocktakeNote();
        stocktakeNote.setCode(WarehouseSupport.code("STK"));
        stocktakeNote.setStocktakeDate(VnTime.nowUtc());
        stocktakeNote.setCreatedBy(SecurityUtils.getCurrentUserId());
        stocktakeNote.setHandleBy(request.handleBy());
        stocktakeNote.setStatus(StocktakeStatus.DRAFT);
        StocktakeNote savedNote = notes.save(stocktakeNote);
        List<StocktakeItem> stocktakeItems = new ArrayList<>();
        for (StockLot stockLot : lockedLots) {
            if (stockLot.getCurrentQuantity().signum() <= 0
                    || (stockLot.getStatus() != LotStatus.STORAGE && stockLot.getStatus() != LotStatus.EXPIRED)) {
                throw new AppException(WarehouseErrorCode.LOT_NOT_COUNTABLE);
            }
            StocktakeItem stocktakeItem = new StocktakeItem();
            stocktakeItem.setNoteId(savedNote.getNoteId()); stocktakeItem.setProductId(stockLot.getProductId()); stocktakeItem.setLotId(stockLot.getLotId());
            stocktakeItem.setSystemQuantity(stockLot.getCurrentQuantity()); stocktakeItem.setUnitCost(stockLot.getUnitCost());
            stocktakeItems.add(stocktakeItem);
        }
        items.saveAll(stocktakeItems);
        support.refreshProductStatuses(productIds);
        return detail(savedNote, stocktakeItems);
    }

    @Override @Transactional(readOnly = true)
    public List<StaffAssignee> assignees() {
        WarehouseSupport.requireRole("MANAGER");
        List<User> staff = users.findByRoleInAndStatusOrderByCreatedAtDescUserIdAsc(List.of(Role.STAFF), UserStatus.ACTIVE);
        Map<UUID, Long> openCounts = new HashMap<>();
        if (!staff.isEmpty()) {
            notes.countOpenByHandler(staff.stream().map(User::getUserId).toList())
                    .forEach(row -> openCounts.put(row.getUserId(), row.getTotal()));
        }
        return staff.stream().map(user -> new StaffAssignee(user.getUserId(), user.getFullName(), user.getEmail(),
                user.getPhone(), openCounts.getOrDefault(user.getUserId(), 0L))).toList();
    }

    @Override @Transactional
    public StocktakeDetailResponse assign(UUID noteId, UUID staffId) {
        WarehouseSupport.requireRole("MANAGER");
        StocktakeNote note = notes.lockById(noteId).orElseThrow(() -> new AppException(WarehouseErrorCode.STOCKTAKE_NOT_FOUND));
        if (note.getStatus() != StocktakeStatus.DRAFT) throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_INVALID_STATUS, Map.of("currentStatus", note.getStatus()));
        validateStaff(staffId);
        note.setHandleBy(staffId);
        note.setUpdatedAt(VnTime.nowUtc());
        return detail(note, items.findByNoteIdOrderByItemId(noteId));
    }

    private void validateStaff(UUID staffId) {
        if (users.findById(staffId).filter(user -> user.getRole() == Role.STAFF
                && user.getStatus() == UserStatus.ACTIVE).isEmpty()) {
            throw new AppException(WarehouseErrorCode.STOCKTAKE_ASSIGNEE_INVALID);
        }
    }

    private void requireAssignee(StocktakeNote note) {
        WarehouseSupport.requireRole("STAFF");
        if (!Objects.equals(note.getHandleBy(), SecurityUtils.getCurrentUserId())) {
            throw new AppException(WarehouseErrorCode.WAREHOUSE_NOTE_NOT_ASSIGNED);
        }
    }

    @Override @Transactional
    public StocktakeDetailResponse count(UUID noteId, StocktakeCountRequest request) {
        StocktakeNote stocktakeNote = notes.lockById(noteId).orElseThrow(() -> new AppException(WarehouseErrorCode.STOCKTAKE_NOT_FOUND));
        requireAssignee(stocktakeNote);
        if (stocktakeNote.getStatus() != StocktakeStatus.ASSIGNED) throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_INVALID_STATUS, Map.of("currentStatus", stocktakeNote.getStatus()));
        List<StocktakeItem> stocktakeItems = items.findByNoteIdOrderByItemId(noteId);
        updateCounts(stocktakeItems, request);
        return detail(stocktakeNote, stocktakeItems);
    }

    private void updateCounts(List<StocktakeItem> stocktakeItems, StocktakeCountRequest request) {
        Map<UUID, StocktakeItem> itemsById = new HashMap<>();
        stocktakeItems.forEach(stocktakeItem -> itemsById.put(stocktakeItem.getItemId(), stocktakeItem));
        Set<UUID> countedItemIds = new HashSet<>();
        for (StocktakeCountRequest.CountedProduct productCount : request.products()) {
            Set<UUID> productLotItemIds = new HashSet<>();
            for (StocktakeCountRequest.CountedLot lotCount : productCount.lots()) {
                if (!productLotItemIds.add(lotCount.itemId()) || !countedItemIds.add(lotCount.itemId())) throw new AppException(WarehouseErrorCode.STOCKTAKE_COUNT_DUPLICATE);
                StocktakeItem stocktakeItem = itemsById.get(lotCount.itemId());
                if (stocktakeItem == null || !stocktakeItem.getProductId().equals(productCount.productId())) throw new AppException(WarehouseErrorCode.STOCKTAKE_ITEM_MISMATCH);
                BigDecimal damaged = lotCount.damagedQuantity();
                String damageReason = lotCount.damageReason();
                if (damaged == null) {
                    damaged = stocktakeItem.getDamagedQuantity();
                    if (damaged == null) damaged = BigDecimal.ZERO;
                    if (damageReason == null) damageReason = stocktakeItem.getDamageReason();
                }
                if (lotCount.actualQuantity() == null || lotCount.actualQuantity().signum() < 0) {
                    throw new AppException(WarehouseErrorCode.STOCKTAKE_ACTUAL_QUANTITY_INVALID);
                }
                if (damaged.signum() < 0 || damaged.compareTo(lotCount.actualQuantity()) > 0) {
                    throw new AppException(WarehouseErrorCode.STOCKTAKE_DAMAGED_QUANTITY_INVALID);
                }
                stocktakeItem.setActualQuantity(lotCount.actualQuantity());
                stocktakeItem.setDamagedQuantity(damaged);
                stocktakeItem.setDamageReason(damaged.signum() > 0 ? damageReason : null);
                stocktakeItem.setReason(lotCount.reason());
                stocktakeItem.setNote(lotCount.note());
            }
        }
    }

    @Override @Transactional
    public StocktakeDetailResponse complete(UUID noteId, StocktakeCountRequest request) {
        StocktakeNote stocktakeNote = notes.lockById(noteId).orElseThrow(() -> new AppException(WarehouseErrorCode.STOCKTAKE_NOT_FOUND));
        requireAssignee(stocktakeNote);
        if (stocktakeNote.getStatus() != StocktakeStatus.ASSIGNED) throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_INVALID_STATUS, Map.of("currentStatus", stocktakeNote.getStatus()));
        List<StocktakeItem> stocktakeItems = items.findByNoteIdOrderByItemId(noteId);
        if (request != null) updateCounts(stocktakeItems, request);
        if (stocktakeItems.isEmpty()) throw new AppException(WarehouseErrorCode.STOCKTAKE_EMPTY);
        List<UUID> productIds = stocktakeItems.stream().map(StocktakeItem::getProductId).distinct().sorted().toList();
        support.lockProducts(productIds);
        List<StockLot> lockedLots = lots.lockByLotIds(stocktakeItems.stream().map(StocktakeItem::getLotId).toList());
        Map<UUID, StockLot> lotsById = new HashMap<>();
        lockedLots.forEach(stockLot -> lotsById.put(stockLot.getLotId(), stockLot));
        boolean requiresReview = false;
        for (StocktakeItem stocktakeItem : stocktakeItems) {
            if (stocktakeItem.getActualQuantity() == null) throw new AppException(WarehouseErrorCode.STOCKTAKE_COUNT_INCOMPLETE);
            StockLot stockLot = lotsById.get(stocktakeItem.getLotId());
            if (stockLot == null) throw new AppException(WarehouseErrorCode.STOCKTAKE_LOT_MISSING);
            if (stockLot.getCurrentQuantity().compareTo(stocktakeItem.getSystemQuantity()) != 0) throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_LOT_CHANGED, WarehouseSupport.lotData(stocktakeItem.getLotId(), stockLot));
            BigDecimal difference = stocktakeItem.getActualQuantity().subtract(stocktakeItem.getSystemQuantity());
            if (difference.signum() != 0 && (stocktakeItem.getReason() == null || stocktakeItem.getReason().isBlank())) throw new AppException(WarehouseErrorCode.STOCKTAKE_DIFF_REASON_REQUIRED);
            BigDecimal costAmount = WarehouseSupport.money(difference.multiply(stocktakeItem.getUnitCost()));
            if (costAmount.precision() - costAmount.scale() > 13) throw new AppException(WarehouseErrorCode.AMOUNT_OUT_OF_RANGE);
            stocktakeItem.setDiffQuantity(difference); stocktakeItem.setCostAmount(costAmount);
            BigDecimal damaged = stocktakeItem.getDamagedQuantity();
            if (damaged != null && damaged.signum() > 0
                    && (stocktakeItem.getDamageReason() == null || stocktakeItem.getDamageReason().isBlank())) {
                throw new AppException(WarehouseErrorCode.STOCKTAKE_DAMAGE_REASON_REQUIRED);
            }
            requiresReview |= difference.signum() != 0 || (damaged != null && damaged.signum() > 0);
        }
        LocalDateTime now = VnTime.nowUtc();
        if (!requiresReview) stocktakeNote.setStatus(StocktakeStatus.COMPLETED);
        stocktakeNote.setReviewRequired(requiresReview);
        stocktakeNote.setReviewReturnReason(null);
        stocktakeNote.setCountsSubmittedAt(now);
        stocktakeNote.setUpdatedAt(now);
        notes.save(stocktakeNote);
        if (!requiresReview) support.refreshProductStatuses(productIds);
        return detail(stocktakeNote, stocktakeItems);
    }

    @Override @Transactional
    public StocktakeDetailResponse approve(UUID noteId) {
        StocktakeNote note = lockPendingReview(noteId);
        List<StocktakeItem> counts = items.findByNoteIdOrderByItemId(noteId);
        if (counts.isEmpty()) throw new AppException(WarehouseErrorCode.STOCKTAKE_EMPTY);
        List<UUID> productIds = counts.stream().map(StocktakeItem::getProductId).distinct().sorted().toList();
        support.lockProducts(productIds);
        List<UUID> lotIds = counts.stream().map(StocktakeItem::getLotId).toList();
        Map<UUID, StockLot> lockedLots = new HashMap<>();
        lots.lockByLotIds(lotIds).forEach(lot -> lockedLots.put(lot.getLotId(), lot));
        LocalDateTime now = VnTime.nowUtc();
        Map<UUID, BigDecimal> stockDeltas = new HashMap<>();
        boolean hasDamage = false;
        for (StocktakeItem count : counts) {
            StockLot lot = lockedLots.get(count.getLotId());
            if (lot == null || lot.getCurrentQuantity().compareTo(count.getSystemQuantity()) != 0
                    || (lot.getStatus() != LotStatus.STORAGE && lot.getStatus() != LotStatus.EXPIRED)) {
                throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_LOT_CHANGED, WarehouseSupport.lotData(count.getLotId(), lot));
            }
            if (count.getDiffQuantity().signum() != 0) {
                StocktakeSurplus.post(noteId, count, lot, VnTime.toVnDate(now), stockTransactions, stockDeltas);
            }
            hasDamage |= count.getDamagedQuantity() != null && count.getDamagedQuantity().signum() > 0;
        }
        if (!stockDeltas.isEmpty()) support.adjustStock(stockDeltas);
        note.setReviewedBy(SecurityUtils.getCurrentUserId());
        note.setReviewedAt(now);
        note.setUpdatedAt(now);
        if (!hasDamage) note.setStatus(StocktakeStatus.COMPLETED);
        support.refreshProductStatuses(productIds);
        return detail(notes.save(note), counts);
    }

    @Override @Transactional
    public StocktakeDetailResponse returnForCorrection(UUID noteId, String reason) {
        StocktakeNote note = lockPendingReview(noteId);
        if (reason == null || reason.isBlank() || reason.strip().length() > 1000) {
            throw new AppException(WarehouseErrorCode.STOCKTAKE_RETURN_REASON_INVALID);
        }
        note.setCountsSubmittedAt(null);
        note.setReviewReturnReason(reason.strip());
        note.setUpdatedAt(VnTime.nowUtc());
        return detail(notes.save(note), items.findByNoteIdOrderByItemId(noteId));
    }

    private StocktakeNote lockPendingReview(UUID noteId) {
        WarehouseSupport.requireRole("MANAGER");
        StocktakeNote note = notes.lockById(noteId).orElseThrow(() -> new AppException(WarehouseErrorCode.STOCKTAKE_NOT_FOUND));
        if (note.getStatus() != StocktakeStatus.PENDING_REVIEW) throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_INVALID_STATUS, Map.of("currentStatus", note.getStatus()));
        return note;
    }

    @Override @Transactional
    public StocktakeNoteResponse cancel(UUID noteId) {
        StocktakeNote stocktakeNote = notes.lockById(noteId).orElseThrow(() -> new AppException(WarehouseErrorCode.STOCKTAKE_NOT_FOUND));
        WarehouseSupport.requireRole("MANAGER");
        if (stocktakeNote.getStatus() == StocktakeStatus.COMPLETED || stocktakeNote.getStatus() == StocktakeStatus.CANCELLED || stocktakeNote.getReviewedAt() != null) {
            throw WarehouseSupport.error(WarehouseErrorCode.STOCKTAKE_INVALID_STATUS, Map.of("currentStatus", stocktakeNote.getStatus()));
        }
        stockOutNotes.findByStocktakeNoteIdAndStatus(noteId, NoteStatus.PENDING).ifPresent(disposal -> {
            if (disposal.getApprovedAt() != null) {
                throw new AppException(WarehouseErrorCode.STOCKTAKE_DISPOSAL_APPROVED);
            }
            disposal.setStatus(NoteStatus.CANCELLED);
            disposal.setUpdatedAt(VnTime.nowUtc());
        });
        List<UUID> productIds = items.findByNoteIdOrderByItemId(noteId).stream()
                .map(StocktakeItem::getProductId).distinct().toList();
        if (!productIds.isEmpty()) support.lockProducts(productIds);
        stocktakeNote.setStatus(StocktakeStatus.CANCELLED);
        stocktakeNote.setUpdatedAt(VnTime.nowUtc());
        support.refreshProductStatuses(productIds);
        StocktakeNote saved = notes.save(stocktakeNote);
        return StocktakeNoteResponse.of(saved, userNames(List.of(saved)));
    }

    /** Full names of every handler, creator and reviewer of the given notes, loaded in one query. */
    private Map<UUID, String> userNames(Collection<StocktakeNote> stocktakeNotes) {
        List<UUID> userIds = stocktakeNotes.stream()
                .flatMap(note -> java.util.stream.Stream.of(note.getHandleBy(), note.getCreatedBy(), note.getReviewedBy()))
                .filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> names = new HashMap<>();
        if (!userIds.isEmpty()) users.findAllById(userIds).forEach(user -> names.put(user.getUserId(), user.getFullName()));
        return names;
    }

    private StocktakeDetailResponse detail(StocktakeNote stocktakeNote, List<StocktakeItem> stocktakeItems) {
        Map<UUID, String> lotCodes = new HashMap<>();
        Map<UUID, String> productNames = new HashMap<>();
        if (!stocktakeItems.isEmpty()) {
            lots.findAllById(stocktakeItems.stream().map(StocktakeItem::getLotId).distinct().toList())
                    .forEach(lot -> lotCodes.put(lot.getLotId(), lot.getLotCode()));
            lots.findProductNames(stocktakeItems.stream().map(StocktakeItem::getProductId).distinct().toList())
                    .forEach(product -> productNames.put(product.getProductId(), product.getName()));
        }
        Map<UUID, List<StocktakeItemResponse>> itemsByProductId = new LinkedHashMap<>();
        stocktakeItems.stream().sorted(Comparator.comparing(StocktakeItem::getProductId).thenComparing(StocktakeItem::getLotId))
                .forEach(stocktakeItem -> itemsByProductId.computeIfAbsent(stocktakeItem.getProductId(), productId -> new ArrayList<>())
                        .add(new StocktakeItemResponse(stocktakeItem, lotCodes.get(stocktakeItem.getLotId()),
                                productNames.get(stocktakeItem.getProductId()))));
        List<StocktakeDetailResponse.ProductLots> products = itemsByProductId.entrySet().stream()
                .map(entry -> new StocktakeDetailResponse.ProductLots(entry.getKey(), List.copyOf(entry.getValue()))).toList();
        String pendingDisposalCode = stocktakeNote.getStatus() == StocktakeStatus.PENDING_DISPOSAL
                ? stockOutNotes.findByStocktakeNoteIdAndStatus(stocktakeNote.getNoteId(), NoteStatus.PENDING)
                    .map(StockOutNote::getCode).orElse(null)
                : null;
        return new StocktakeDetailResponse(StocktakeNoteResponse.of(stocktakeNote, userNames(List.of(stocktakeNote))),
                products, pendingDisposalCode);
    }
}
