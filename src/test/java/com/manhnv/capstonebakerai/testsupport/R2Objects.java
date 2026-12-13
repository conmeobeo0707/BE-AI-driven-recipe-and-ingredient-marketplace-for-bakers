package com.manhnv.capstonebakerai.testsupport;

import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

public final class R2Objects {

    private R2Objects() {
    }

    /** An R2 object stream as {@code R2StorageService.openStream} returns it, with Content-Length from its size. */
    public static ResponseInputStream<GetObjectResponse> stream(byte[] content) {
        return stream(new ByteArrayInputStream(content), content.length);
    }

    public static ResponseInputStream<GetObjectResponse> stream(InputStream content, long contentLength) {
        return new ResponseInputStream<>(
                GetObjectResponse.builder().contentLength(contentLength).build(),
                AbortableInputStream.create(content));
    }
}
