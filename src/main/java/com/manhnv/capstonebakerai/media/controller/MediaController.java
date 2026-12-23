package com.manhnv.capstonebakerai.media.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.media.dto.request.CompleteVideoUploadRequest;
import com.manhnv.capstonebakerai.media.dto.request.CreateVideoUploadRequest;
import com.manhnv.capstonebakerai.media.dto.response.MediaResponse;
import com.manhnv.capstonebakerai.media.dto.response.VideoUploadUrlResponse;
import com.manhnv.capstonebakerai.media.service.MediaService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/media")
@RequiredArgsConstructor
public class MediaController {

    private final MediaService mediaService;

    @Operation(summary = "Upload nhiều ảnh và tạo media IMAGE", description = "Multipart request: files bắt buộc, nhận từ 1 đến 10 ảnh; mỗi ảnh tối đa 5 MB và tổng dung lượng tối đa 25 MB. Hỗ trợ JPEG, PNG và WebP.")
    @PostMapping(
            value = "/images",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<ApiResponse<List<MediaResponse>>> uploadImages(
            @RequestPart("files") List<MultipartFile> files
    ) {
        return ResponseEntity.ok(
                ApiResponse.success(mediaService.uploadImages(files))
        );
    }

    @Operation(summary = "Tạo presigned URL để upload một video", description = """
            Bước 1 của upload video. Hỗ trợ MP4, MOV và WebM, tối đa 100 MB.
            Sau đó PUT nội dung file thẳng lên uploadUrl với đúng header Content-Type trong response,
            không gửi Authorization, file phải đúng bằng size đã khai báo.
            Khi PUT thành công thì gọi /api/v1/media/videos/complete.""")
    @PostMapping("/videos/presign")
    public ResponseEntity<ApiResponse<VideoUploadUrlResponse>> createVideoUpload(
            @Valid @RequestBody CreateVideoUploadRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponse.success(mediaService.createVideoUpload(request))
        );
    }

    @Operation(summary = "Hoàn tất upload video và tạo media VIDEO", description = """
            Bước cuối của upload video, gọi sau khi PUT file lên uploadUrl thành công.
            Kiểm tra dung lượng và nội dung file rồi tạo media TEMP.
            Nếu bị lỗi mạng hoặc 5xx có thể gọi lại với cùng uploadId, không cần upload lại.""")
    @PostMapping("/videos/complete")
    public ResponseEntity<ApiResponse<MediaResponse>> completeVideoUpload(
            @Valid @RequestBody CompleteVideoUploadRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponse.success(mediaService.completeVideoUpload(request.uploadId()))
        );
    }

    @Operation(summary = "Xóa ảnh theo media ID", description = "Xóa ảnh theo media ID. Chỉ xóa được ảnh có status TEMP hoặc DELETING.")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<MediaResponse>> deleteImage(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(mediaService.deleteMedia(id)));
    }
}
