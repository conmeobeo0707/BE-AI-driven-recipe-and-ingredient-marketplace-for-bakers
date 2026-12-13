package com.manhnv.capstonebakerai.videoextraction.client;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Wraps the R2 object stream: turns every read failure into {@link SourceReadException} and counts the bytes
 * read, so the Gemini upload can tell an R2 failure apart from a Gemini failure, including an R2 connection
 * that ends early without an error.
 */
public class R2SourceStream extends FilterInputStream {

    private final long contentLength;
    private long bytesRead;
    private volatile boolean failed;

    public R2SourceStream(InputStream in, long contentLength) {
        super(in);
        this.contentLength = contentLength;
    }

    public long contentLength() {
        return contentLength;
    }

    public long bytesRead() {
        return bytesRead;
    }

    /** True once a read from R2 has failed, whatever the HTTP client later did with that exception. */
    public boolean failed() {
        return failed;
    }

    @Override
    public int read() throws IOException {
        int value;
        try {
            value = super.read();
        } catch (IOException | RuntimeException exception) {
            failed = true;
            throw new SourceReadException(exception);
        }
        if (value >= 0) {
            bytesRead++;
        } else {
            checkComplete();
        }
        return value;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        int count;
        try {
            count = super.read(b, off, len);
        } catch (IOException | RuntimeException exception) {
            failed = true;
            throw new SourceReadException(exception);
        }
        if (count > 0) {
            bytesRead += count;
        } else if (count < 0) {
            checkComplete();
        }
        return count;
    }

    // R2 closing the connection early shows up as an early end of stream, not as an error.
    private void checkComplete() throws SourceReadException {
        if (bytesRead < contentLength) {
            failed = true;
            throw new SourceReadException("Video stream from storage ended after "
                    + bytesRead + " of " + contentLength + " bytes");
        }
    }

    @Override
    public long skip(long n) throws IOException {
        throw new IOException("skip is not supported");
    }

    @Override
    public boolean markSupported() {
        return false;
    }
}
