package com.manhnv.capstonebakerai.support.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

public interface SupportFileService {
    String upload(UUID userId, String folder, MultipartFile file);
    void requireOwned(UUID userId, String folder, String url);
}
