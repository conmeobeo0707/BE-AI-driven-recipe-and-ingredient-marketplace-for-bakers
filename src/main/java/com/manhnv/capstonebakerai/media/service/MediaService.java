package com.manhnv.capstonebakerai.media.service;

import com.manhnv.capstonebakerai.media.dto.request.CreateVideoUploadRequest;
import com.manhnv.capstonebakerai.media.dto.response.MediaResponse;
import com.manhnv.capstonebakerai.media.dto.response.VideoUploadUrlResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface MediaService {
    List<MediaResponse> uploadImages(List<MultipartFile> files);

    VideoUploadUrlResponse createVideoUpload(CreateVideoUploadRequest request);

    MediaResponse completeVideoUpload(String uploadId);

    MediaResponse deleteMedia(UUID id);


}
