package com.manhnv.capstonebakerai.warehouse.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierDebtSummaryResponse;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierRequest;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierResponse;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.service.SupplierService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController @RequestMapping("/api/suppliers")
public class SupplierController {
    private final SupplierService service;
    public SupplierController(SupplierService service){this.service=service;}

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SupplierResponse> create(@Valid @RequestBody SupplierRequest request){return ApiResponse.success(service.create(request));}
    @PutMapping("/{id}")
    public ApiResponse<SupplierResponse> update(@PathVariable UUID id,@Valid @RequestBody SupplierRequest request){return ApiResponse.success(service.update(id,request));}
    @Operation(summary = "Tổng công nợ của mọi nhà cung cấp (chỉ MANAGER)",
            description = "supplierCount: số nhà cung cấp, kể cả NCC đã hết nợ hoặc chưa có phiếu nhập. "
                    + "totalAmount, paidAmount, debtAmount: tổng total_amount, paid_amount, debt_amount của phiếu nhập "
                    + "status = COMPLETED (cùng quy tắc với thẻ nợ NCC của GET /api/v1/staff/reports/cash-flow, "
                    + "nên debtAmount = totalSupplierDebt). Không có phiếu nào thì các số tiền là 0.")
    @PreAuthorize("hasRole('MANAGER')")
    @GetMapping("/debt-summary")
    public ApiResponse<SupplierDebtSummaryResponse> debtSummary(){return ApiResponse.success(service.getDebtSummary());}
    @GetMapping("/{id}")
    public ApiResponse<SupplierResponse> get(@PathVariable UUID id){return ApiResponse.success(service.get(id));}
    @GetMapping("/{id}/stock-in-notes")
    public ApiResponse<Page<StockInNote>> stockInHistory(@PathVariable UUID id,
            @RequestParam(required=false) NoteStatus status,
            @PageableDefault(size=20,sort="createdAt",direction=Sort.Direction.DESC) Pageable pageable){
        return ApiResponse.success(service.getStockInHistory(id,status,pageable));
    }
    @GetMapping
    public ApiResponse<Page<SupplierResponse>> list(@RequestParam(required=false) String keyword,
            @PageableDefault(size=20,sort="supplierName",direction=Sort.Direction.ASC) Pageable pageable){return ApiResponse.success(service.list(keyword,pageable));}
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable UUID id){service.delete(id);return ApiResponse.success(null);}
}
