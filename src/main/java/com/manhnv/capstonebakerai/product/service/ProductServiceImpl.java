package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.product.dtos.*;
import com.manhnv.capstonebakerai.product.entities.*;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.exception.ProductErrorCode;
import com.manhnv.capstonebakerai.product.repository.*;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.function.Function;
import java.util.*;

@Service
@Transactional
public class ProductServiceImpl implements ProductService {
    private final ProductRepository products;
    private final ProductUnitRepository units;
    private final ChildProductRepository children;
    private final UnitPriceHistoryRepository priceHistory;
    private final ProductCategoryRepository categories;
    private final StockLotRepository stockLots;
    private final MediaRepository mediaRepository;
    private final R2StorageService storageService;

    public ProductServiceImpl(ProductRepository products, ProductUnitRepository units,
            ChildProductRepository children, UnitPriceHistoryRepository priceHistory,
            ProductCategoryRepository categories, StockLotRepository stockLots,
            MediaRepository mediaRepository, R2StorageService storageService) {
        this.products = products;
        this.units = units;
        this.children = children;
        this.priceHistory = priceHistory;
        this.categories = categories;
        this.stockLots = stockLots;
        this.mediaRepository = mediaRepository;
        this.storageService = storageService;
    }

    @Override
    public ProductResponse create(ProductUpsertRequest request) {
        validateProductRequest(request);
        if (request.units() == null || request.units().isEmpty())
            throw new AppException(ProductErrorCode.PRODUCT_UNIT_REQUIRED);
        if (request.units().stream().anyMatch(unit -> unit != null && unit.unitId() != null))
            throw invalid("Unit IDs must not be provided when creating a product");
        if (products.existsBySkuIgnoreCase(request.sku().trim()))
            throw new AppException(ProductErrorCode.DUPLICATE_SKU);
        validateCategory(request.categoryId());
        Set<UUID> componentIds = componentIds(request.comboItems());
        if (!componentIds.isEmpty()) lockProductsAndParentCombos(componentIds);
        Product product = new Product();
        attachProductImage(request.imgUrl(), null);
        apply(product, request, true);
        Product savedProduct = products.save(product);
        synchronizeUnits(savedProduct.getProductId(), request.units());
        applyComboItems(savedProduct, request.comboItems(), savedProduct.isCombo());
        synchronizeComboWeights(savedProduct);
        refreshStatuses(List.of(savedProduct.getProductId()));
        return toResponse(savedProduct);
    }

    @Override
    public ProductResponse update(UUID productId, ProductUpsertRequest request) {
        validateProductRequest(request);
        Product product = lockEntity(productId, request.comboItems());
        if (!product.getSku().equalsIgnoreCase(request.sku().trim())
                && products.existsBySkuIgnoreCase(request.sku().trim()))
            throw new AppException(ProductErrorCode.DUPLICATE_SKU);
        validateCategory(request.categoryId());
        boolean creatingCombo = !product.isCombo() && Boolean.TRUE.equals(request.combo());
        attachProductImage(request.imgUrl(), product.getImgUrl());
        apply(product, request, false);
        Product updatedProduct = products.save(product);
        if (request.units() != null) {
            if (request.units().isEmpty()) throw new AppException(ProductErrorCode.PRODUCT_UNIT_REQUIRED);
            synchronizeUnits(productId, request.units());
        }
        applyComboItems(updatedProduct, request.comboItems(), creatingCombo);
        synchronizeComboWeights(updatedProduct);
        refreshStatuses(List.of(productId));
        return toResponse(updatedProduct);
    }

    private void attachProductImage(String url, String previousUrl) {
        if (url == null || url.isBlank()) return;

        Media media = mediaRepository.findByUrlForUpdate(url).orElse(null);
        boolean replacingImage = !url.equals(previousUrl);
        if (media == null) {
            if (replacingImage && storageService.publicObjectKey(url).filter(key -> key.startsWith("media/images/")).isPresent()) {
                throw new AppException(ProductErrorCode.PRODUCT_IMAGE_UNAVAILABLE);
            }
            return;
        }
        if (media.getType() != MediaType.IMAGE || media.getStatus() == MediaStatus.DELETING) {
            if (replacingImage) throw new AppException(ProductErrorCode.PRODUCT_IMAGE_UNAVAILABLE);
            return;
        }
        if (media.getStatus() == MediaStatus.TEMP) {
            media.setStatus(MediaStatus.ATTACHED);
            media.setTempSince(null);
        }
    }

    @Override @Transactional(readOnly = true)
    public ProductResponse get(UUID productId) { return toResponse(getEntity(productId)); }

    @Override @Transactional(readOnly = true)
    public Page<ProductResponse> list(UUID categoryId, String brand, String name, String keyword, ProductStatus status, Pageable pageable) {
        if (pageable == null || pageable.isUnpaged() || pageable.getPageNumber() < 0
                || pageable.getPageSize() < 1 || pageable.getPageSize() > 100)
            throw invalid("Page must be non-negative and page size cannot exceed 100");
        if (brand != null && brand.length() > 255) throw error(ProductErrorCode.KEYWORD_TOO_LONG, Map.of("field", "brand", "maxLength", 255));
        if (name != null && name.length() > 255) throw error(ProductErrorCode.KEYWORD_TOO_LONG, Map.of("field", "name", "maxLength", 255));
        if (keyword != null && keyword.length() > 255) throw error(ProductErrorCode.KEYWORD_TOO_LONG, Map.of("field", "keyword", "maxLength", 255));
        Set<String> sortableFields = Set.of("productId", "sku", "name", "brand", "status", "createdAt", "updatedAt", "stockQuantity");
        for (Sort.Order order : pageable.getSort()) {
            if (!sortableFields.contains(order.getProperty())) throw invalid("Unsupported product sort field");
        }
        Sort sort = pageable.getSort();
        if (sort.getOrderFor("productId") == null) sort = sort.and(Sort.by("productId"));
        Pageable stablePage = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);

        Specification<Product> spec = (root, query, cb) -> cb.conjunction();
        if (categoryId != null)
            spec = spec.and((root, query, cb) -> cb.equal(root.get("categoryId"), categoryId));
        if (brand != null && !brand.isBlank())
            spec = spec.and((root, query, cb) -> cb.equal(cb.lower(root.get("brand")), brand.trim().toLowerCase()));
        if (name != null && !name.isBlank()) {
            String nameKeyword = "%" + name.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("name")), nameKeyword));
        }
        if (keyword != null && !keyword.isBlank()) {
            String search = "%" + keyword.trim().toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("name")), search, '!'),
                    cb.like(cb.lower(root.get("sku")), search, '!')));
        }
        if (status != null)
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));

        LocalDateTime now = VnTime.nowUtc();
        return products.findAll(spec, stablePage).map(product -> toResponse(product, now, null));
    }

    /** Soft delete: the schema has status values but no deleted_at column. */
    @Override
    public void deactivate(UUID productId) {
        Product product = lockEntity(productId);
        product.setStatus(ProductStatus.DISCONTINUE);
        products.save(product);
        refreshStatuses(List.of(productId));
    }

    private void synchronizeUnits(UUID productId, List<ProductUnitRequest> requests) {
        getEntity(productId);
        if (requests == null || requests.isEmpty()) throw new AppException(ProductErrorCode.PRODUCT_UNIT_REQUIRED);
        List<ProductUnit> existingUnits = units.findByProductId(productId);
        Set<UUID> seen = new HashSet<>();
        Set<String> requestedNames = new HashSet<>();
        long activeBaseCount = 0;
        for (ProductUnitRequest request : requests) {
            validateUnit(request);
            if (request.unitId() != null) {
                if (!seen.add(request.unitId())) throw new AppException(ProductErrorCode.PRODUCT_UNIT_DUPLICATE);
                if (units.findByUnitIdAndProductId(request.unitId(), productId).isEmpty())
                    throw new AppException(ProductErrorCode.PRODUCT_UNIT_NOT_FOUND);
            }
            boolean active = request.status() == null || request.status() == UnitStatus.ACTIVE;
            if (!requestedNames.add(request.unitName().trim().toLowerCase(Locale.ROOT)))
                throw error(ProductErrorCode.PRODUCT_UNIT_NAME_DUPLICATE, Map.of("unitName", request.unitName().trim()));
            if (active) {
                if (Boolean.TRUE.equals(request.base())) activeBaseCount++;
            }
            if (active && Boolean.TRUE.equals(request.base())
                    && request.conversionFactor().compareTo(BigDecimal.ONE) != 0)
                throw new AppException(ProductErrorCode.PRODUCT_BASE_UNIT_FACTOR_INVALID);
        }
        if (activeBaseCount != 1) throw new AppException(ProductErrorCode.PRODUCT_BASE_UNIT_INVALID);

        Map<UUID, ProductUnit> existingById = new HashMap<>();
        existingUnits.forEach(unit -> existingById.put(unit.getUnitId(), unit));
        UUID updatedBy = null;
        for (ProductUnitRequest request : requests) {
            ProductUnit unit = request.unitId() == null ? new ProductUnit() : existingById.get(request.unitId());
            boolean priceChanged = unit.getUnitId() == null || unit.getSellingPrice() == null
                    || unit.getSellingPrice().compareTo(request.sellingPrice()) != 0;
            unit.setProductId(productId);
            unit.setUnitName(request.unitName().trim());
            unit.setConversionFactor(request.conversionFactor());
            unit.setBase(Boolean.TRUE.equals(request.base()));
            unit.setSale(request.sale() == null || request.sale());
            unit.setSellingPrice(request.sellingPrice());
            unit.setStatus(request.status() == null ? UnitStatus.ACTIVE : request.status());
            unit.setWeightGram(request.weightGram());
            ProductUnit saved = units.save(unit);
            if (priceChanged) {
                if (updatedBy == null) updatedBy = SecurityUtils.getCurrentUserId();
                UnitPriceHistory history = new UnitPriceHistory();
                history.setUnitId(saved.getUnitId());
                history.setUpdatedBy(updatedBy);
                history.setSellingPrice(saved.getSellingPrice());
                priceHistory.save(history);
            }
        }
        for (ProductUnit existing : existingUnits) {
            if (!seen.contains(existing.getUnitId())) {
                existing.setStatus(UnitStatus.INACTIVE);
                existing.setBase(false);
                units.save(existing);
            }
        }
    }

    @Override @Transactional(readOnly = true)
    public List<UnitPriceHistoryResponse> getUnitPriceHistory(UUID productId, UUID unitId) {
        if (units.findByUnitIdAndProductId(unitId, productId).isEmpty())
            throw new AppException(ProductErrorCode.PRODUCT_UNIT_NOT_FOUND);
        return priceHistory.findByUnitIdOrderByCreatedAtDesc(unitId).stream()
                .map(priceHistoryEntry -> new UnitPriceHistoryResponse(priceHistoryEntry.getUnitHistoryId(), priceHistoryEntry.getUnitId(), priceHistoryEntry.getUpdatedBy(),
                        priceHistoryEntry.getSellingPrice(), priceHistoryEntry.getCreatedAt())).toList();
    }

    @Override
    public List<ComboItemRequest> setComboItems(UUID productId, List<ComboItemRequest> items) {
        Product parent = lockEntity(productId, items);
        replaceComboItems(parent, items);
        synchronizeComboWeights(parent);
        refreshStatuses(List.of(productId));
        return List.copyOf(items);
    }

    private void synchronizeComboWeights(Product product) {
        if (!product.isCombo()) return;
        BigDecimal baseWeight = comboBaseWeight(product.getProductId(), new HashSet<>());
        for (ProductUnit unit : units.findByProductId(product.getProductId())) {
            if (unit.getStatus() != UnitStatus.ACTIVE) continue;
            BigDecimal weight = baseWeight.multiply(unit.getConversionFactor()).setScale(0, java.math.RoundingMode.HALF_UP);
            if (weight.signum() <= 0 || weight.compareTo(BigDecimal.valueOf(1_000_000)) > 0) {
                throw new AppException(ProductErrorCode.COMBO_WEIGHT_OUT_OF_RANGE);
            }
            unit.setWeightGram(weight.intValueExact());
        }
    }

    private BigDecimal comboBaseWeight(UUID id, Set<UUID> path) {
        Product product = getEntity(id);
        if (!product.isCombo()) {
            ProductUnit base = units.findByProductIdAndBaseTrueAndStatus(id, UnitStatus.ACTIVE)
                    .orElseThrow(() -> error(ProductErrorCode.COMBO_ITEM_NO_BASE_UNIT, productData(product)));
            if (base.getWeightGram() == null || base.getWeightGram() <= 0) {
                throw error(ProductErrorCode.COMBO_ITEM_NO_WEIGHT, productData(product));
            }
            return BigDecimal.valueOf(base.getWeightGram());
        }
        if (!path.add(id)) throw new AppException(ProductErrorCode.COMBO_CYCLE);
        List<ChildProduct> parts = children.findByParentProductId(id);
        if (parts.isEmpty()) throw new AppException(ProductErrorCode.COMBO_EMPTY);
        BigDecimal total = BigDecimal.ZERO;
        for (ChildProduct part : parts) {
            total = total.add(comboBaseWeight(part.getChildrenProductId(), path).multiply(part.getQuantity()));
        }
        path.remove(id);
        return total.setScale(0, java.math.RoundingMode.HALF_UP);
    }

    private void applyComboItems(Product parent, List<ComboItemRequest> items, boolean required) {
        if (items != null || required) replaceComboItems(parent, items);
    }

    private void replaceComboItems(Product parent, List<ComboItemRequest> items) {
        UUID productId = parent.getProductId();
        if (!parent.isCombo()) throw new AppException(ProductErrorCode.PRODUCT_NOT_COMBO);
        if (items == null || items.isEmpty()) throw new AppException(ProductErrorCode.COMBO_EMPTY);
        Set<UUID> unique = new HashSet<>();
        for (ComboItemRequest item : items) {
            if (item == null || item.productId() == null || item.quantity() == null || item.quantity().signum() <= 0
                    || !fits(item.quantity(), 10, 2))
                throw invalid("Each combo item needs a product and a positive quantity");
            if (item.productId().equals(productId)) throw new AppException(ProductErrorCode.COMBO_CYCLE);
            if (!unique.add(item.productId())) throw new AppException(ProductErrorCode.COMBO_ITEM_DUPLICATE);
            getEntity(item.productId());
            if (canReach(item.productId(), productId, new HashSet<>()))
                throw new AppException(ProductErrorCode.COMBO_CYCLE);
        }
        children.deleteByParentProductId(productId);
        for (ComboItemRequest item : items) {
            ChildProduct child = new ChildProduct();
            child.setParentProductId(productId);
            child.setChildrenProductId(item.productId());
            child.setQuantity(item.quantity());
            children.save(child);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComboItemRequest> getComboItems(UUID productId) {
        Product product = getEntity(productId);
        if (!product.isCombo()) throw new AppException(ProductErrorCode.PRODUCT_NOT_COMBO);
        return children.findByParentProductId(productId).stream()
                .map(childProduct -> new ComboItemRequest(childProduct.getChildrenProductId(), childProduct.getQuantity()))
                .toList();
    }

    @Override @Transactional(readOnly = true)
    public BigDecimal calculateComboStock(UUID productId) {
        Product product = getEntity(productId);
        if (!product.isCombo()) throw new AppException(ProductErrorCode.PRODUCT_NOT_COMBO);
        BigDecimal quantity = saleableQuantity(product, VnTime.nowUtc());
        ProductStatus status = effectiveStatus(product, quantity, unitsForAvailability(product, quantity));
        return status == ProductStatus.ACTIVE ? quantity : BigDecimal.ZERO;
    }

    @Override @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> getSaleRequirements(UUID productId) {
        Map<UUID, BigDecimal> requirements = new HashMap<>();
        Optional<Product> unavailable = collectRequirements(getEntity(productId), BigDecimal.ONE, new HashSet<>(), requirements, true);
        if (unavailable.isPresent()) {
            Product failedProduct = unavailable.get();
            ProductErrorCode code = failedProduct.getStatus() == ProductStatus.DISCONTINUE
                    ? ProductErrorCode.PRODUCT_DISCONTINUED : ProductErrorCode.COMBO_REQUIREMENTS_INCOMPLETE;
            throw error(code, productData(failedProduct));
        }
        return Map.copyOf(requirements);
    }

    @Override
    public List<InventoryProduct> lockInventoryProducts(Collection<UUID> productIds) {
        if (productIds == null || productIds.isEmpty()) throw invalid("At least one product is required");
        Set<UUID> requestedIds = new HashSet<>(productIds);
        List<Product> locked = lockProductsAndParentCombos(productIds).stream()
                .filter(product -> requestedIds.contains(product.getProductId())).toList();
        if (locked.size() != requestedIds.size()) throw new AppException(ProductErrorCode.PRODUCT_NOT_FOUND);
        return locked.stream().map(product -> new InventoryProduct(product.getProductId(), nz(product.getStockQuantity()), product.isCombo(), product.getStatus(), product.getName())).toList();
    }

    @Override @Transactional(readOnly = true)
    public InventoryProduct getInventoryProduct(UUID productId) {
        Product product = getEntity(productId);
        return new InventoryProduct(product.getProductId(), nz(product.getStockQuantity()), product.isCombo(), product.getStatus(), product.getName());
    }

    @Override @Transactional(readOnly = true)
    public InventoryUnit getActiveInventoryUnit(UUID productId, UUID unitId) {
        ProductUnit unit = units.findByUnitIdAndProductId(unitId, productId)
                .orElseThrow(() -> inventoryUnitError(ProductErrorCode.PRODUCT_UNIT_NOT_FOUND, productId, unitId));
        if (unit.getStatus() != UnitStatus.ACTIVE) {
            throw inventoryUnitError(ProductErrorCode.PRODUCT_UNIT_INACTIVE, productId, unitId);
        }
        return new InventoryUnit(unit.getUnitId(),unit.getProductId(),unit.getConversionFactor(),unit.isBase(),unit.getUnitName());
    }

    @Override @Transactional(readOnly = true)
    public InventoryUnit getActiveBaseInventoryUnit(UUID productId) {
        ProductUnit unit=units.findByProductIdAndBaseTrueAndStatus(productId,UnitStatus.ACTIVE)
                .orElseThrow(() -> error(ProductErrorCode.PRODUCT_BASE_UNIT_MISSING, Map.of("productId", productId)));
        return new InventoryUnit(unit.getUnitId(),unit.getProductId(),unit.getConversionFactor(),unit.isBase(),unit.getUnitName());
    }

    @Override
    public void adjustInventoryStock(Map<UUID, BigDecimal> stockDeltas) {
        if(stockDeltas==null||stockDeltas.isEmpty())return;
        List<UUID> productIds = stockDeltas.keySet().stream().sorted().toList();
        List<Product> lockedProducts = lockProductsAndParentCombos(productIds);
        Map<UUID, Product> productsById = new HashMap<>();
        lockedProducts.forEach(product -> productsById.put(product.getProductId(), product));
        for (UUID productId : productIds) {
            Product product = productsById.get(productId);
            if (product == null) throw new AppException(ProductErrorCode.PRODUCT_NOT_FOUND);
            BigDecimal delta = stockDeltas.get(productId);
            if(product.isCombo())throw invalid("Inventory cannot be adjusted directly for combo products");
            if(delta==null)continue;
            BigDecimal updated=nz(product.getStockQuantity()).add(delta);
            if(updated.signum()<0)throw error(ProductErrorCode.STOCK_DATA_INCONSISTENT, Map.of("productId", productId));
            if(!fits(updated,10,2))throw error(ProductErrorCode.STOCK_QUANTITY_OUT_OF_RANGE, Map.of("productId", productId));
            product.setStockQuantity(updated);
        }
    }

    @Override
    public void refreshStatuses(Collection<UUID> productIds) {
        if (productIds.isEmpty()) return;
        List<Product> affectedProducts = lockProductsAndParentCombos(productIds);
        // Warehouse writes must be visible to the native saleable-stock query.
        products.flush();
        LocalDateTime now = VnTime.nowUtc();
        Map<UUID, BigDecimal> saleableByProduct = new HashMap<>();
        for (Product product : affectedProducts) {
            if (product.getStatus() == ProductStatus.DISCONTINUE) continue;
            BigDecimal saleable = calculateStock(product,
                    item -> saleableByProduct.computeIfAbsent(item.getProductId(), id -> saleableStock(item, now)), true);
            ProductStatus status = effectiveStatus(product, saleable, unitsForAvailability(product, saleable));
            if (product.getStatus() != status) product.setStatus(status);
        }
    }

    private List<Product> lockProductsAndParentCombos(Collection<UUID> productIds) {
        Set<UUID> affectedIds = new HashSet<>(productIds);
        List<UUID> pending = List.copyOf(affectedIds);
        while (!pending.isEmpty()) {
            pending = children.findParentProductIds(pending).stream().filter(affectedIds::add).toList();
        }
        return products.lockProducts(affectedIds.stream().sorted().toList());
    }

    @Override @Transactional(readOnly = true)
    public List<ProductResponse> listLowStockProducts() {
        return products.findLowStockProducts(ProductStatus.DISCONTINUE).stream().map(this::toResponse).toList();
    }

    private List<ProductUnit> unitsForAvailability(Product product, BigDecimal saleable) {
        if (saleable.signum() <= 0 || product.getStatus() == ProductStatus.DISCONTINUE) return List.of();
        return units.findByProductId(product.getProductId());
    }

    private ProductStatus effectiveStatus(Product product, BigDecimal saleable, List<ProductUnit> productUnits) {
        if (product.getStatus() == ProductStatus.DISCONTINUE) return ProductStatus.DISCONTINUE;
        boolean canSell = productUnits.stream().anyMatch(unit -> canSellUnit(unit, saleable));
        return canSell ? ProductStatus.ACTIVE : ProductStatus.INACTIVE;
    }

    private boolean canSellUnit(ProductUnit unit, BigDecimal saleable) {
        return unit.getStatus() == UnitStatus.ACTIVE && unit.isSale()
                && unit.getWeightGram() != null && unit.getWeightGram() > 0
                && unit.getConversionFactor() != null && unit.getConversionFactor().signum() > 0
                && saleable.compareTo(unit.getConversionFactor()) >= 0;
    }

    private BigDecimal saleableQuantity(Product product, LocalDateTime now) {
        return calculateStock(product, item -> saleableStock(item, now), true);
    }

    private BigDecimal saleableStock(Product product, LocalDateTime now) {
        return nz(stockLots.sumSaleableQuantity(product.getProductId(), VnTime.toVnDate(now), now)).max(BigDecimal.ZERO);
    }

    private BigDecimal calculateStock(Product product, Function<Product, BigDecimal> componentQuantity, boolean saleable) {
        if (saleable && product.getStatus() == ProductStatus.DISCONTINUE) return BigDecimal.ZERO;
        if (!product.isCombo()) return componentQuantity.apply(product);

        Map<UUID, BigDecimal> requirements = new HashMap<>();
        if (collectRequirements(product, BigDecimal.ONE, new HashSet<>(), requirements, saleable).isPresent()) {
            return BigDecimal.ZERO;
        }
        return requirements.entrySet().stream()
                .map(entry -> componentQuantity.apply(getEntity(entry.getKey()))
                        .divide(entry.getValue(), 6, RoundingMode.DOWN))
                .min(BigDecimal::compareTo)
                .orElse(BigDecimal.ZERO);
    }

    // Returns the first product preventing a complete set of requirements, or empty on success.
    private Optional<Product> collectRequirements(Product product, BigDecimal quantity, Set<UUID> path,
                                                  Map<UUID, BigDecimal> requirements, boolean saleable) {
        if (saleable && product.getStatus() == ProductStatus.DISCONTINUE) return Optional.of(product);
        UUID productId = product.getProductId();
        if (!product.isCombo()) {
            requirements.merge(productId, quantity, BigDecimal::add);
            return Optional.empty();
        }

        if (!path.add(productId)) throw new AppException(ProductErrorCode.COMBO_CYCLE);
        List<ChildProduct> parts = children.findByParentProductId(productId);
        if (parts.isEmpty()) return Optional.of(product);
        for (ChildProduct part : parts) {
            Optional<Product> unavailable = collectRequirements(getEntity(part.getChildrenProductId()),
                    quantity.multiply(part.getQuantity()), path, requirements, saleable);
            if (unavailable.isPresent()) return unavailable;
        }
        path.remove(productId);
        return Optional.empty();
    }

    private boolean canReach(UUID from, UUID target, Set<UUID> visited) {
        if (from.equals(target)) return true;
        if (!visited.add(from)) return false;
        for (ChildProduct child : children.findByParentProductId(from))
            if (canReach(child.getChildrenProductId(), target, visited)) return true;
        return false;
    }

    private ProductResponse toResponse(Product product) {
        List<WholesaleDiscountTier> wholesaleTiers = product.getWholesaleDiscountTiers().stream()
                .sorted(Comparator.comparing(ProductWholesaleDiscountTier::getMinBaseQuantity))
                .map(tier -> new WholesaleDiscountTier(tier.getMinBaseQuantity(), tier.getDiscountPercent()))
                .toList();
        return toResponse(product, VnTime.nowUtc(), wholesaleTiers);
    }

    private ProductResponse toResponse(Product product, LocalDateTime now, List<WholesaleDiscountTier> wholesaleTiers) {
        BigDecimal stock = calculateStock(product, item -> nz(item.getStockQuantity()), false);
        BigDecimal saleable = saleableQuantity(product, now);
        List<ProductUnit> productUnits = units.findByProductId(product.getProductId());
        ProductStatus responseStatus = product.getStatus();
        BigDecimal saleableInUnits = product.isCombo() && responseStatus != ProductStatus.ACTIVE ? BigDecimal.ZERO : saleable;
        boolean expiryEnabled = product.hasExpiryDiscount();
        var expiryStock = expiryEnabled && responseStatus == ProductStatus.ACTIVE
                ? stockLots.expiryDiscountAvailability(product.getProductId(), VnTime.toVnDate(now), now,
                        VnTime.toVnDate(now).plusDays(product.getExpiryDiscountWithinDays())) : null;
        BigDecimal discountQuantity = expiryStock == null ? BigDecimal.ZERO : nz(expiryStock.getDiscountQuantity());
        return new ProductResponse(product.getProductId(), product.getSku(), product.getName(), product.getDescription(),
                product.getCategoryId(), product.getImgUrl(), product.getDiscountPercent(), product.getStorageGuide(),
                product.getMinStock(), product.getMaxStock(), stock, saleableInUnits, responseStatus, product.getBrand(),
                product.isCombo(), product.getCreatedAt(), product.getUpdatedAt(), productUnits.stream()
                        .map(unit -> toUnitResponse(product, unit, saleableInUnits, discountQuantity)).toList(),
                new ExpiryDiscountConfig(expiryEnabled, product.getExpiryDiscountWithinDays(), product.getExpiryDiscountPercent()),
                expiryStock == null ? null : expiryStock.getNearestExpiryDate(), discountQuantity, wholesaleTiers);
    }

    private ProductUnitResponse toUnitResponse(Product product, ProductUnit unit, BigDecimal saleable, BigDecimal discountQuantity) {
        BigDecimal available = canSellUnit(unit, saleable)
                ? saleable.divide(unit.getConversionFactor(), 0, RoundingMode.DOWN) : BigDecimal.ZERO;
        BigDecimal expiryPrice = ProductPricing.expiryDiscountUnitPrice(product, unit);
        BigDecimal discountedUnits = expiryPrice != null && available.signum() > 0
                ? discountQuantity.divide(unit.getConversionFactor(), 0, RoundingMode.DOWN).min(available) : BigDecimal.ZERO;
        return new ProductUnitResponse(unit.getUnitId(), unit.getUnitName(), unit.getConversionFactor(),
                unit.isBase(), unit.isSale(), unit.getSellingPrice(), unit.getStatus(), unit.getWeightGram(), available,
                discountedUnits, discountedUnits.signum() > 0 ? expiryPrice : null);
    }

    private Product getEntity(UUID id) {
        return products.findById(id).orElseThrow(() -> new AppException(ProductErrorCode.PRODUCT_NOT_FOUND));
    }
    private Product lockEntity(UUID id) {
        return lockEntity(id, null);
    }

    private Product lockEntity(UUID id, List<ComboItemRequest> components) {
        Set<UUID> ids = componentIds(components);
        ids.add(id);
        return lockProductsAndParentCombos(ids).stream().filter(product -> id.equals(product.getProductId())).findFirst()
                .orElseThrow(() -> new AppException(ProductErrorCode.PRODUCT_NOT_FOUND));
    }

    private Set<UUID> componentIds(List<ComboItemRequest> components) {
        Set<UUID> ids = new HashSet<>();
        if (components != null) {
            for (ComboItemRequest item : components) {
                if (item != null && item.productId() != null) ids.add(item.productId());
            }
        }
        return ids;
    }

    private void validateCategory(UUID id) {
        if (id != null && !categories.existsById(id)) throw new AppException(ProductErrorCode.PRODUCT_CATEGORY_NOT_FOUND);
    }
    private void apply(Product product, ProductUpsertRequest request, boolean creating) {
        boolean clearingCombo = product.isCombo() && Boolean.FALSE.equals(request.combo());
        product.setSku(request.sku().trim()); product.setName(request.name().trim()); product.setDescription(request.description());
        product.setCategoryId(request.categoryId()); product.setImgUrl(request.imgUrl());
        product.setDiscountPercent(request.discountPercent() == null ? BigDecimal.ZERO : request.discountPercent());
        product.setStorageGuide(request.storageGuide()); product.setMinStock(request.minStock() == null ? BigDecimal.ZERO : request.minStock());
        product.setMaxStock(request.maxStock()); product.setBrand(request.brand());
        // Only discontinuation is persisted. In-stock and out-of-stock are derived from availability.
        if (request.status() == ProductStatus.DISCONTINUE) product.setStatus(ProductStatus.DISCONTINUE);
        if (request.combo() != null) product.setCombo(request.combo()); else if (creating) product.setCombo(false);
        ExpiryDiscountConfig expiry = request.expiryDiscount();
        if (expiry != null && expiry.enabled() && product.isCombo()) {
            throw new AppException(ProductErrorCode.COMBO_EXPIRY_DISCOUNT_NOT_SUPPORTED);
        }
        if (expiry != null || product.isCombo()) {
            product.setExpiryDiscountWithinDays(expiry != null && expiry.enabled() ? expiry.withinDays() : null);
            product.setExpiryDiscountPercent(expiry != null && expiry.enabled() ? expiry.percent() : null);
        }
        if (clearingCombo) children.deleteByParentProductId(product.getProductId());
        if (request.wholesaleDiscountTiers() != null) {
            updateWholesaleDiscountTiers(product, request.wholesaleDiscountTiers());
        }
    }

    private void updateWholesaleDiscountTiers(Product product, List<WholesaleDiscountTier> requested) {
        Map<BigDecimal, BigDecimal> newRates = new TreeMap<>();
        for (WholesaleDiscountTier tier : requested) {
            newRates.put(tier.minBaseQuantity(), tier.discountPercent());
        }

        List<ProductWholesaleDiscountTier> existing = product.getWholesaleDiscountTiers();
        existing.removeIf(tier -> !newRates.containsKey(tier.getMinBaseQuantity()));
        for (ProductWholesaleDiscountTier tier : existing) {
            tier.setDiscountPercent(newRates.remove(tier.getMinBaseQuantity()));
        }
        newRates.forEach((quantity, percent) -> existing.add(new ProductWholesaleDiscountTier(product, quantity, percent)));
    }

    private void validateProductRequest(ProductUpsertRequest request) {
        if (request == null || request.sku() == null || request.sku().isBlank() || request.name() == null || request.name().isBlank())
            throw invalid("SKU and name are required");
        if (request.discountPercent() != null && (request.discountPercent().signum() < 0 || request.discountPercent().compareTo(new BigDecimal("100")) > 0))
            throw invalid("discountPercent must be between 0 and 100");
        if ((request.discountPercent() != null && !fits(request.discountPercent(), 5, 2))
                || (request.minStock() != null && !fits(request.minStock(), 10, 2))
                || (request.maxStock() != null && !fits(request.maxStock(), 10, 2)))
            throw invalid("A numeric product field exceeds its database precision");
        if (request.minStock() != null && request.minStock().signum() < 0) throw invalid("minStock cannot be negative");
        if (request.maxStock() != null && request.maxStock().signum() < 0) throw invalid("maxStock cannot be negative");
        if (request.minStock() != null && request.maxStock() != null && request.maxStock().compareTo(request.minStock()) < 0)
            throw new AppException(ProductErrorCode.PRODUCT_STOCK_LIMIT_INVALID);
        ExpiryDiscountConfig expiry = request.expiryDiscount();
        if (expiry != null && expiry.enabled()
                && (expiry.withinDays() == null || expiry.withinDays() < 0 || expiry.withinDays() > 3650
                || expiry.percent() == null || expiry.percent().signum() <= 0
                || expiry.percent().compareTo(new BigDecimal("100")) >= 0 || !fits(expiry.percent(), 5, 2))) {
            throw new AppException(ProductErrorCode.PRODUCT_EXPIRY_DISCOUNT_INVALID);
        }
        if (request.wholesaleDiscountTiers() != null) {
            validateWholesaleDiscountTiers(request.wholesaleDiscountTiers());
        }
    }

    private void validateWholesaleDiscountTiers(List<WholesaleDiscountTier> tiers) {
        Set<BigDecimal> thresholds = new TreeSet<>();
        for (WholesaleDiscountTier tier : tiers) {
            if (tier == null || tier.minBaseQuantity() == null || tier.minBaseQuantity().signum() <= 0
                    || !fits(tier.minBaseQuantity(), 10, 2)) {
                throw new AppException(ProductErrorCode.WHOLESALE_TIER_QUANTITY_INVALID);
            }
            if (!thresholds.add(tier.minBaseQuantity())) {
                throw new AppException(ProductErrorCode.WHOLESALE_TIER_DUPLICATE);
            }
            if (tier.discountPercent() == null || tier.discountPercent().signum() <= 0
                    || tier.discountPercent().compareTo(BigDecimal.valueOf(100)) >= 0
                    || !fits(tier.discountPercent(), 5, 2)) {
                throw new AppException(ProductErrorCode.WHOLESALE_TIER_DISCOUNT_INVALID);
            }
        }
    }
    private void validateUnit(ProductUnitRequest unitRequest) {
        if (unitRequest == null || unitRequest.unitName() == null || unitRequest.unitName().isBlank() || unitRequest.conversionFactor() == null
                || unitRequest.conversionFactor().signum() <= 0 || !fits(unitRequest.conversionFactor(), 10, 2)
                || unitRequest.base() == null || unitRequest.sellingPrice() == null || unitRequest.sellingPrice().signum() < 0
                || !fits(unitRequest.sellingPrice(), 15, 2) || unitRequest.unitName().trim().length() > 100)
            throw invalid("Unit name, positive conversion factor, and non-negative selling price are required");
        boolean sale = unitRequest.sale() == null || unitRequest.sale();
        if (sale && (unitRequest.weightGram() == null || unitRequest.weightGram() <= 0))
            throw error(ProductErrorCode.PRODUCT_UNIT_WEIGHT_REQUIRED, Map.of("unitName", unitRequest.unitName().trim()));
    }
    private AppException inventoryUnitError(ProductErrorCode code, UUID productId, UUID unitId) {
        Map<String, Object> data = new HashMap<>();
        data.put("productId", productId);
        data.put("unitId", unitId);
        products.findById(productId).map(Product::getName).ifPresent(name -> data.put("productName", name));
        return error(code, data);
    }

    private Map<String, Object> productData(Product product) {
        Map<String, Object> data = new HashMap<>();
        data.put("productId", product.getProductId());
        if (product.getName() != null) data.put("productName", product.getName());
        return data;
    }

    private AppException error(ProductErrorCode code, Map<String, Object> data) {
        return new AppException(code, code.getMessage(), data);
    }

    private AppException invalid(String message) { return new AppException(ProductErrorCode.INVALID_REQUEST, message); }
    private BigDecimal nz(BigDecimal value) { return value == null ? BigDecimal.ZERO : value; }
    private boolean fits(BigDecimal value, int precision, int scale) {
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() <= scale && normalized.precision() - normalized.scale() <= precision - scale;
    }
}
