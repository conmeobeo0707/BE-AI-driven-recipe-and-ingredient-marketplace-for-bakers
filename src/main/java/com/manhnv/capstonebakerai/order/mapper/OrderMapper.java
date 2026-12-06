package com.manhnv.capstonebakerai.order.mapper;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.order.dto.response.*;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.entity.OrderHistory;
import com.manhnv.capstonebakerai.order.entity.OrderItem;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = VnTime.class)
public interface OrderMapper {

    OrderItemResponse toItemResponse(OrderItem item);

    @Mapping(source = "customer.id", target = "customerId")
    @Mapping(target = "createdBy", ignore = true)
    OrderResponse toResponse(Order order);

    @Mapping(source = "customer.id", target = "customerId")
    OrderSummaryResponse toSummary(Order order);

    OrderTrackingResponse toTracking(Order order);

    OrderHistoryResponse toHistoryResponse(OrderHistory history);

    OrderHistoryStaffResponse toHistoryStaffResponse(OrderHistory history);
}

