package com.manhnv.capstonebakerai.recipe.helper;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeCatalogErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

    public static Map<UUID, Long> toCountMap(List<Object[]> rows) {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static boolean isStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> STAFF_ROLES.contains(a.getAuthority()));
    }
}
