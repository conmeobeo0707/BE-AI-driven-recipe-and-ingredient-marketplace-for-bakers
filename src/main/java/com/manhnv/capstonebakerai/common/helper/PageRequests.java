package com.manhnv.capstonebakerai.common.helper;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Builds a {@link PageRequest} from raw {@code page}/{@code size} query parameters.
 * {@link PageRequest#of} throws {@link IllegalArgumentException} for a negative page or a size
 * below 1, which would otherwise surface as a 500; this answers 400 INVALID_PAGE_REQUEST instead.
 */
public final class PageRequests {
    private static final int MIN_PAGE = 0;
    private static final int MIN_SIZE = 1;

    private PageRequests() {
    }

    public static PageRequest of(int page, int size, Sort sort) {
        if (page < MIN_PAGE || size < MIN_SIZE) {
            throw new AppException(CommonErrorCode.INVALID_PAGE_REQUEST);
        }
        return PageRequest.of(page, size, sort);
    }
}
