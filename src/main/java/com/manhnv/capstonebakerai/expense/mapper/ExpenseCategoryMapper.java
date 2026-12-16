package com.manhnv.capstonebakerai.expense.mapper;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.expense.dto.response.ExpenseCategoryResponse;
import com.manhnv.capstonebakerai.expense.entity.ExpenseCategory;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring", uses = VnTime.class)
public interface ExpenseCategoryMapper {
    ExpenseCategoryResponse toResponse(ExpenseCategory entity);
}
