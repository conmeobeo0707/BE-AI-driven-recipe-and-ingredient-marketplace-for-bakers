package com.manhnv.capstonebakerai.order.service;

import com.manhnv.capstonebakerai.order.dto.request.*;
import com.manhnv.capstonebakerai.order.dto.response.*;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.enums.PaymentMethod;
import com.manhnv.capstonebakerai.order.enums.RevenuePeriodType;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.voucher.dto.request.ValidateVoucherRequest;
import com.manhnv.capstonebakerai.voucher.dto.response.VoucherPreviewResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface OrderService {
    // Customer
    OrderResponse createForCustomer(UUID userId, CreateOrderRequest request);
    Page<OrderSummaryResponse> getMyOrders(UUID userId, OrderStatus status, Pageable pageable);
    OrderResponse getMyOrder(UUID userId, UUID orderId);
    OrderTrackingResponse trackMyOrder(UUID userId, UUID orderId);
    OrderResponse cancelByCustomer(UUID userId, UUID orderId, CancelOrderRequest request);
    OrderResponse confirmReceived(UUID userId, UUID orderId);

    void syncStatusFromShipment(UUID orderId, OrderStatus next);
    void markPaidOrderPending(UUID orderId);
    List<ShippingRateResponse> previewShippingRates(ShippingRatesRequest request);
    List<ShippingRateResponse> previewQuoteShippingRates(UUID staffUserId, boolean manager, QuoteShippingRatesRequest request);
    VoucherPreviewResponse previewVoucher(UUID userId, ValidateVoucherRequest request);
    List<OrderHistoryResponse> getMyOrderHistory(UUID userId, UUID orderId);
    ExpectedPointsResponse previewExpectedPoints(UUID userId, PreviewPointsRequest request);
    List<ShippingRateResponse> previewReplacementRates(UUID originalId, Map<UUID, Integer> missing);
    UUID createReplacement(UUID originalId, Map<UUID, Integer> missing, boolean deductStock, String rateId, UUID managerId);

    // Staff/Manager
    OrderResponse createByStaff(UUID staffUserId, boolean manager, StaffCreateOrderRequest request);
    Page<OrderSummaryResponse> getAllForStaff(OrderStatus status, PaymentMethod paymentMethod, Pageable pageable);
    OrderResponse getForStaff(UUID orderId);
    OrderResponse updateStatus(UUID orderId, OrderStatus next);
    OrderResponse cancelByStaff(UUID orderId, CancelOrderRequest request);
    RevenueReportResponse getRevenueReport(RevenuePeriodType type, LocalDate from, LocalDate to);
    List<OrderHistoryStaffResponse> getOrderHistoryForStaff(UUID orderId);
    OrderStatusSummaryResponse getStatusSummaryForStaff();
}
