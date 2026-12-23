package com.manhnv.capstonebakerai.config;

import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.media.service.R2StorageService.PresignedUpload;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class R2UploadUrlTest {

    // A browser can only send the headers it knows about, so nothing else may be part of the signature.
    @Test
    void createUploadUrl_shouldSignOnlyTypeLengthAndHost() {
        R2Properties properties = new R2Properties(URI.create("https://account.r2.example.com"), "key", "secret",
                "pub", "priv", "https://cdn.example.com", Duration.ofMinutes(10));
        try (S3Presigner presigner = new R2Config().r2Presigner(properties)) {
            PresignedUpload upload = new R2StorageService(null, presigner, properties)
                    .createUploadUrl(R2BucketType.PRIVATE, "uploads/videos/u/a.mp4", "video/mp4", 1000);

            assertThat(upload.url().toString())
                    .startsWith("https://account.r2.example.com/priv/uploads/videos/u/a.mp4?")
                    .contains("X-Amz-SignedHeaders=content-length%3Bcontent-type%3Bhost&")
                    .contains("X-Amz-Expires=600")
                    .doesNotContainIgnoringCase("checksum");
            assertThat(upload.expiresAt()).isAfter(Instant.now().plusSeconds(500));
        }
    }
}
