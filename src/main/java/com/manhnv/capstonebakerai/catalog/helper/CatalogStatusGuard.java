package com.manhnv.capstonebakerai.catalog.helper;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;

public final class CatalogStatusGuard {

    private static final Set<String> STAFF_ROLES = Set.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_BAKER_STAFF");

    private CatalogStatusGuard() {}

    public static CatalogStatus viewableStatus(CatalogStatus requested) {
        CatalogStatus status = requested == null ? CatalogStatus.PUBLISHED : requested;
        if (status != CatalogStatus.PUBLISHED && !isStaff()) {
            throw new AppException(RecipeCatalogErrorCode.STATUS_FORBIDDEN);
        }
        return status;
    }

    public static void requirePublished(CatalogStatus status, String name) {
        if (status != CatalogStatus.PUBLISHED) {
            throw new AppException(RecipeCatalogErrorCode.NOT_PUBLISHED, "'" + name + "' has not been approved yet");
        }
    }

    private static boolean isStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> STAFF_ROLES.contains(a.getAuthority()));
    }
}
