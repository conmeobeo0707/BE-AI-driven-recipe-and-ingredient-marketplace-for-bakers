package com.manhnv.capstonebakerai.media.service;

import com.manhnv.capstonebakerai.config.R2Properties;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.ContentStreamProvider;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.MetadataDirective;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class R2StorageService {

    private final S3Client r2Client;
    private final S3Presigner r2Presigner;
    private final R2Properties properties;

    public void upload(R2BucketType bucketType, String objectKey, byte[] content, String contentType) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucketName(bucketType))
                .key(objectKey)
                .contentType(contentType)
                .build();

        r2Client.putObject(request, RequestBody.fromBytes(content));
    }

    /**
     * Streams the content to R2 without loading it into memory. The SDK asks the provider for a new stream
     * on every retry, so the provider must reopen the content from the start each time.
     */
    public void upload(
            R2BucketType bucketType,
            String objectKey,
            ContentStreamProvider content,
            long contentLength,
            String contentType
    ) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucketName(bucketType))
                .key(objectKey)
                .contentType(contentType)
                .build();

        r2Client.putObject(request, RequestBody.fromContentProvider(content, contentLength, contentType));
    }

    public void delete(R2BucketType bucketType, String objectKey) {
        r2Client.deleteObject(DeleteObjectRequest.builder()
                .bucket(bucketName(bucketType))
                .key(objectKey)
                .build());
    }

    public boolean exists(R2BucketType bucketType, String objectKey) {
        try {
            r2Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucketName(bucketType))
                    .key(objectKey)
                    .build());
            return true;
        } catch (NoSuchKeyException exception) {
            return false;
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                return false;
            }
            throw exception;
        }
    }

    public Optional<StoredObject> find(R2BucketType bucketType, String objectKey) {
        try {
            HeadObjectResponse head = r2Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucketName(bucketType))
                    .key(objectKey)
                    .build());
            return Optional.of(new StoredObject(head.contentLength(), head.eTag()));
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    /** Fails if the object no longer has this etag. */
    public byte[] readFirstBytes(R2BucketType bucketType, String objectKey, String etag, int count) {
        return r2Client.getObjectAsBytes(GetObjectRequest.builder()
                        .bucket(bucketName(bucketType))
                        .key(objectKey)
                        .ifMatch(etag)
                        .range("bytes=0-" + (count - 1))
                        .build())
                .asByteArray();
    }

    /** Copies inside R2, without the content passing through the app. Fails if the source no longer has this etag. */
    public void copy(
            R2BucketType sourceBucket,
            String sourceKey,
            String sourceEtag,
            R2BucketType targetBucket,
            String targetKey,
            String contentType
    ) {
        r2Client.copyObject(CopyObjectRequest.builder()
                .sourceBucket(bucketName(sourceBucket))
                .sourceKey(sourceKey)
                .copySourceIfMatch(sourceEtag)
                .destinationBucket(bucketName(targetBucket))
                .destinationKey(targetKey)
                .metadataDirective(MetadataDirective.REPLACE)
                .contentType(contentType)
                .build());
    }

    public long contentLength(R2BucketType bucketType, String objectKey) {
        return r2Client.headObject(HeadObjectRequest.builder()
                        .bucket(bucketName(bucketType))
                        .key(objectKey)
                        .build())
                .contentLength();
    }

    public byte[] download(R2BucketType bucketType, String objectKey) {
        return r2Client.getObjectAsBytes(GetObjectRequest.builder()
                        .bucket(bucketName(bucketType))
                        .key(objectKey)
                        .build())
                .asByteArray();
    }

    /**
     * Opens the object as a stream. The caller must close it, otherwise the HTTP connection is not released.
     * {@code response().contentLength()} is the object size from R2's metadata.
     */
    public ResponseInputStream<GetObjectResponse> openStream(R2BucketType bucketType, String objectKey) {
        return r2Client.getObject(GetObjectRequest.builder()
                .bucket(bucketName(bucketType))
                .key(objectKey)
                .build());
    }

    public Optional<String> publicObjectKey(String url) {
        String baseUrl = properties.publicUrl();
        if (url == null || baseUrl == null || baseUrl.isBlank()) {
            return Optional.empty();
        }
        String base = baseUrl.replaceAll("/+$", "") + "/";
        return url.startsWith(base) && url.length() > base.length()
                ? Optional.of(url.substring(base.length()))
                : Optional.empty();
    }

    /** The upload must send exactly this content type and length, because both are part of the signature. */
    public PresignedUpload createUploadUrl(
            R2BucketType bucketType,
            String objectKey,
            String contentType,
            long contentLength
    ) {
        PutObjectRequest objectRequest = PutObjectRequest.builder()
                .bucket(bucketName(bucketType))
                .key(objectKey)
                .contentType(contentType)
                .contentLength(contentLength)
                .build();

        PresignedPutObjectRequest presigned = r2Presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(properties.presignedUrlDuration())
                .putObjectRequest(objectRequest)
                .build());
        return new PresignedUpload(presigned.url(), presigned.expiration());
    }

    public URL createDownloadUrl(R2BucketType bucketType, String objectKey) {
        return createDownloadUrl(bucketType, objectKey, properties.presignedUrlDuration());
    }

    public URL createDownloadUrl(R2BucketType bucketType, String objectKey, Duration duration) {
        return r2Presigner.presignGetObject(GetObjectPresignRequest.builder()
                        .signatureDuration(duration)
                        .getObjectRequest(request -> request
                                .bucket(bucketName(bucketType))
                                .key(objectKey))
                        .build())
                .url();
    }

    public String publicUrl(String objectKey) {
        String baseUrl = properties.publicUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("R2 public URL is not configured");
        }
        return baseUrl.replaceAll("/+$", "") + "/" + objectKey;
    }

    private String bucketName(R2BucketType bucketType) {
        return switch (bucketType) {
            case PUBLIC -> properties.publicBucket();
            case PRIVATE -> properties.privateBucket();
        };
    }

    public record PresignedUpload(URL url, Instant expiresAt) {
    }

    public record StoredObject(long size, String etag) {
    }
}
