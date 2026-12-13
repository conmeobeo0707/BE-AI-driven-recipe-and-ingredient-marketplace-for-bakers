package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse.Item;
import com.manhnv.capstonebakerai.report.enums.BakerTodoKey;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.TodoCounts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BakerDashboardServiceImpl implements BakerDashboardService {

    private final BakerDashboardRepository repository;

    @Override
    @Transactional(readOnly = true)
    public BakerTodoResponse getTodo(UUID currentUserId, DashboardScope scope) {
        TodoCounts counts = repository.countTodo(
                currentUserId,
                scope == DashboardScope.ALL,
                LocalDateTime.now(ZoneOffset.UTC).minus(DashboardThresholds.STALE_DRAFT_AGE)
        );
        return new BakerTodoResponse(Arrays.stream(BakerTodoKey.values())
                .map(key -> new Item(key, countOf(key, counts)))
                .toList());
    }

    private static long countOf(BakerTodoKey key, TodoCounts counts) {
        return switch (key) {
            case UNANSWERED_COMMENT -> counts.getUnansweredComment();
            case INGREDIENT_APPROVAL -> counts.getIngredientApproval();
            case TOOL_APPROVAL -> counts.getToolApproval();
            case UNIT_APPROVAL -> counts.getUnitApproval();
            case VEGETARIAN_TAG -> counts.getVegetarianTag();
            case VIDEO_FAILED -> counts.getVideoFailed();
            case STALE_DRAFT -> counts.getStaleDraft();
        };
    }
}
