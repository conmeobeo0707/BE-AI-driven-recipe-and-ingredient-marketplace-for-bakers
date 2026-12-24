package com.manhnv.capstonebakerai.warehouse.controller;
import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.warehouse.dto.*;
import com.manhnv.capstonebakerai.warehouse.enums.StocktakeStatus;
import com.manhnv.capstonebakerai.warehouse.service.StocktakeService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.domain.Sort;
import java.util.*;
@RestController @RequestMapping("/api/warehouse/stocktakes")
public class StocktakeController {
 private static final String NOTE_FIELDS = " `note` giữ mọi trường của phiếu và có thêm handleByName, createdByName, reviewedByName "
         + "(họ tên; null khi id null hoặc user không còn).";
 private static final String DETAIL_FIELDS = NOTE_FIELDS
         + " Mỗi dòng trong products[].lots[] có thêm lotCode và productName (null khi lô/sản phẩm không còn).";
 private final StocktakeService service;public StocktakeController(StocktakeService service){this.service=service;}
 @Operation(summary = "Tạo phiếu kiểm kê (MANAGER)", description = "Trả chi tiết phiếu." + DETAIL_FIELDS)
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public ApiResponse<StocktakeDetailResponse> create(@Valid @RequestBody StocktakeCreateRequest request){return ApiResponse.success(service.create(request));}
 @Operation(summary = "Staff ACTIVE có thể được phân công kiểm kê (MANAGER)",
         description = "Mỗi người gồm userId, fullName, email (null nếu không có), phoneNumber (null nếu không có) và "
                 + "openStocktakeCount: số phiếu người đó còn phải làm (trạng thái ASSIGNED hoặc PENDING_DISPOSAL).")
 @GetMapping("/assignees") public ApiResponse<java.util.List<StocktakeService.StaffAssignee>> assignees(){return ApiResponse.success(service.assignees());}
 @Operation(summary = "Phân công staff cho phiếu DRAFT (MANAGER)", description = "Trả chi tiết phiếu." + DETAIL_FIELDS)
 @PutMapping("/{noteId}/assignee/{staffId}") public ApiResponse<StocktakeDetailResponse> assign(@PathVariable UUID noteId,@PathVariable UUID staffId){return ApiResponse.success(service.assign(noteId,staffId));}
 @Operation(summary = "Lưu số đếm (staff được phân công)", description = "Trả chi tiết phiếu." + DETAIL_FIELDS)
 @PutMapping("/{noteId}/counts") public ApiResponse<StocktakeDetailResponse> count(@PathVariable UUID noteId,@Valid @RequestBody StocktakeCountRequest request){return ApiResponse.success(service.count(noteId,request));}
 @Operation(summary = "Nộp kết quả kiểm kê (staff được phân công)", description = "Trả chi tiết phiếu." + DETAIL_FIELDS)
 @PostMapping("/{noteId}/complete") public ApiResponse<StocktakeDetailResponse> complete(@PathVariable UUID noteId, @Valid @RequestBody(required=false) StocktakeCountRequest request){return ApiResponse.success(service.complete(noteId, request));}
 @Operation(summary = "Duyệt phiếu chờ duyệt (MANAGER)", description = "Trả chi tiết phiếu." + DETAIL_FIELDS)
 @PostMapping("/{noteId}/approve") public ApiResponse<StocktakeDetailResponse> approve(@PathVariable UUID noteId){return ApiResponse.success(service.approve(noteId));}
 public record ReviewReturn(String reason) { }
 @Operation(summary = "Trả phiếu về cho staff đếm lại (MANAGER)", description = "Trả chi tiết phiếu." + DETAIL_FIELDS)
 @PostMapping("/{noteId}/return") public ApiResponse<StocktakeDetailResponse> returnForCorrection(@PathVariable UUID noteId, @RequestBody ReviewReturn request){return ApiResponse.success(service.returnForCorrection(noteId, request.reason()));}
 @Operation(summary = "Hủy phiếu kiểm kê (MANAGER)",
         description = "Trả phiếu: mọi trường của phiếu, thêm handleByName, createdByName, reviewedByName (null khi id null hoặc user không còn).")
 @PostMapping("/{noteId}/cancel") public ApiResponse<StocktakeNoteResponse> cancel(@PathVariable UUID noteId){return ApiResponse.success(service.cancel(noteId));}
 @Operation(summary = "Danh sách phiếu kiểm kê (MANAGER thấy tất cả, STAFF thấy phiếu của mình)",
         description = "Page phiếu: mỗi phần tử có mọi trường của phiếu, thêm handleByName, createdByName, reviewedByName "
                 + "(null khi id null hoặc user không còn).")
 @GetMapping public ApiResponse<Page<StocktakeNoteResponse>> list(@RequestParam(required=false) StocktakeStatus status,
         @RequestParam(required=false) String keyword,
         @PageableDefault(size=20,sort="createdAt",direction=Sort.Direction.DESC) Pageable pageable){return ApiResponse.success(service.list(status,keyword,pageable));}
 @Operation(summary = "Chi tiết phiếu kiểm kê", description = "MANAGER hoặc staff được phân công." + DETAIL_FIELDS)
 @GetMapping("/{noteId}") public ApiResponse<StocktakeDetailResponse> get(@PathVariable UUID noteId){return ApiResponse.success(service.get(noteId));}
}
