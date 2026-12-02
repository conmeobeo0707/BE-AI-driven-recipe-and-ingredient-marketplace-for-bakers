package com.manhnv.capstonebakerai.warehouse.controller;
import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StockInCreateRequest;
import com.manhnv.capstonebakerai.warehouse.dto.StockInStatusSummaryResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StockInUpdateRequest;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.dto.StockInDetailResponse;
import com.manhnv.capstonebakerai.warehouse.service.StockInService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.domain.Sort;
import java.util.UUID;
@RestController @RequestMapping("/api/warehouse/stock-in")
public class StockInController {
 private final StockInService service; public StockInController(StockInService service){this.service=service;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public ApiResponse<StockInNote> create(@Valid @RequestBody StockInCreateRequest request){return ApiResponse.success(service.create(request));}
 @PutMapping("/{id}") public ApiResponse<StockInDetailResponse> update(@PathVariable UUID id,@Valid @RequestBody StockInUpdateRequest request){return ApiResponse.success(service.update(id,request));}
 @PostMapping("/{id}/complete") public ApiResponse<StockInNote> complete(@PathVariable UUID id){return ApiResponse.success(service.complete(id));}
 @PostMapping("/{id}/cancel") public ApiResponse<StockInNote> cancel(@PathVariable UUID id){return ApiResponse.success(service.cancel(id));}
 @GetMapping public ApiResponse<Page<StockInNote>> list(@RequestParam(required=false) NoteStatus status, @RequestParam(required=false) String keyword,
         @PageableDefault(size=20,sort="createdAt",direction=Sort.Direction.DESC) Pageable pageable){return ApiResponse.success(service.list(status,keyword,pageable));}
 @PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
 @io.swagger.v3.oas.annotations.responses.ApiResponse(
         responseCode = "200",
         description = "Thống kê trạng thái phiếu nhập hàng",
         content = @Content(
                 mediaType = "application/json",
                 examples = @ExampleObject(
                         name = "StockInStatusSummaryExample",
                         value = """
                                 {
                                   "success": true,
                                   "message": null,
                                   "data": {
                                     "totalNotes": 134,
                                     "pending": 8,
                                     "totalDebt": 15230000,
                                     "cancelled": 6
                                   }
                                 }
                                 """
                 )
         )
 )
 @GetMapping("/summary") public ApiResponse<StockInStatusSummaryResponse> summary(){return ApiResponse.success(service.getStatusSummary());}
 @GetMapping("/{id}") public ApiResponse<StockInDetailResponse> get(@PathVariable UUID id){return ApiResponse.success(service.get(id));}
}
