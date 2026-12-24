package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierDebtSummaryResponse;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierRequest;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierResponse;
import com.manhnv.capstonebakerai.warehouse.entity.Supplier;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.exception.WarehouseErrorCode;
import com.manhnv.capstonebakerai.warehouse.repository.StockInNoteRepository;
import com.manhnv.capstonebakerai.warehouse.repository.SupplierRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class SupplierServiceImpl implements SupplierService {
    private final SupplierRepository suppliers;
    private final StockInNoteRepository stockInNotes;

    public SupplierServiceImpl(SupplierRepository suppliers, StockInNoteRepository stockInNotes) {
        this.suppliers = suppliers;
        this.stockInNotes = stockInNotes;
    }

    @Override
    public SupplierResponse create(SupplierRequest request) {
        Supplier supplier = new Supplier();
        apply(supplier, request);
        return response(suppliers.save(supplier));
    }

    @Override
    public SupplierResponse update(UUID supplierId, SupplierRequest request) {
        Supplier supplier = suppliers.findById(supplierId).orElseThrow(() -> notFound(supplierId));
        apply(supplier, request);
        return response(suppliers.save(supplier));
    }

    @Override @Transactional(readOnly = true)
    public SupplierResponse get(UUID supplierId) {
        return response(suppliers.findById(supplierId).orElseThrow(() -> notFound(supplierId)));
    }

    @Override @Transactional(readOnly = true)
    public Page<SupplierResponse> list(String keyword, Pageable pageable) {
        String normalizedKeyword = keyword == null || keyword.isBlank() ? null : keyword.trim();
        Pageable stablePage = pageable;
        if (pageable.isPaged() && pageable.getSort().getOrderFor("supplierId") == null) {
            Sort stableSort = pageable.getSort().and(Sort.by("supplierId"));
            stablePage = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), stableSort);
        }
        Page<Supplier> results = normalizedKeyword == null
                ? suppliers.findAll(stablePage) : suppliers.search(normalizedKeyword, stablePage);
        return results.map(this::response);
    }

    @Override @Transactional(readOnly = true)
    public Page<StockInNote> getStockInHistory(UUID supplierId, NoteStatus status, Pageable pageable) {
        if (!suppliers.existsById(supplierId)) throw notFound(supplierId);
        return status == null
                ? stockInNotes.findBySupplierId(supplierId, pageable)
                : stockInNotes.findBySupplierIdAndStatus(supplierId, status, pageable);
    }

    @Override
    public void delete(UUID supplierId) {
        Supplier supplier = suppliers.findById(supplierId).orElseThrow(() -> notFound(supplierId));
        if (stockInNotes.existsBySupplierId(supplierId)) throw new AppException(WarehouseErrorCode.SUPPLIER_IN_USE);
        suppliers.delete(supplier);
    }

    @Override @Transactional(readOnly = true)
    public SupplierDebtSummaryResponse getDebtSummary() {
        StockInNoteRepository.CompletedDebtTotals totals = stockInNotes.sumCompletedDebtTotals();
        return new SupplierDebtSummaryResponse(suppliers.count(),
                orZero(totals.getTotalAmount()), orZero(totals.getPaidAmount()), orZero(totals.getDebtAmount()));
    }

    private BigDecimal orZero(BigDecimal value) { return WarehouseSupport.money(value == null ? BigDecimal.ZERO : value); }

    private void apply(Supplier supplier, SupplierRequest request) {
        supplier.setSupplierName(request.supplierName().trim());
        supplier.setPhoneNumber(clean(request.phoneNumber()));
        supplier.setEmail(clean(request.email()));
        supplier.setAddress(clean(request.address()));
    }

    private String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    private SupplierResponse response(Supplier supplier) {
        return new SupplierResponse(supplier.getSupplierId(), supplier.getSupplierName(), supplier.getPhoneNumber(), supplier.getEmail(), supplier.getAddress(), supplier.getCreatedAt());
    }

    private AppException notFound(UUID supplierId) { return WarehouseSupport.error(WarehouseErrorCode.SUPPLIER_NOT_FOUND, Map.of("supplierId", supplierId)); }
}
