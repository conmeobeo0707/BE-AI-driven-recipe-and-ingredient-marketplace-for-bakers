package com.manhnv.capstonebakerai.support.service;

import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.support.dto.request.*;
import com.manhnv.capstonebakerai.support.dto.response.SupportRequestResponse;
import com.manhnv.capstonebakerai.support.entity.SupportRequest;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface SupportRequestService {
    boolean canRequestRefund(UUID userId, UUID orderId);
    SupportRequestResponse createRefund(UUID userId, UUID orderId, RefundRequest request);
    List<SupportRequestResponse> getMyRequests(UUID userId, UUID orderId);
    Page<SupportRequestResponse> getAll(RequestStatus status, Pageable pageable);
    SupportRequestResponse claim(UUID managerId, UUID id);
    SupportRequestResponse complete(UUID managerId, UUID id, CompleteRefundRequest request);
    SupportRequestResponse reject(UUID managerId, UUID id, RejectSupportRequest request);
    SupportRequestResponse createComplaint(UUID userId, UUID orderId, ComplaintRequest request);
    SupportRequestResponse reply(UUID managerId, UUID id, ReplyComplaintRequest request);
    List<ShippingRateResponse> getReplacementRates(UUID id);
    SupportRequestResponse createReplacement(UUID managerId, UUID id, CreateReplacementRequest req);
    SupportRequestResponse getById(UUID id);
}
