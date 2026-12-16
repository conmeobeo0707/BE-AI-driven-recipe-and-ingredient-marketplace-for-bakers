package com.manhnv.capstonebakerai.support.dto.response;

import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import com.manhnv.capstonebakerai.support.dto.request.ComplaintItemRequest;
import com.manhnv.capstonebakerai.support.entity.SupportRequest;
import com.manhnv.capstonebakerai.support.enums.RequestReason;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.enums.RequestType;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record SupportRequestResponse(
        UUID id, UUID orderId, RequestType type, RequestReason reason, RequestStatus status,
        String bankName, String accountNumber, String accountHolder, BigDecimal refundAmount,
        String rejectReason, String proofImageUrl, UserSummaryResponse claimedBy,
        LocalDateTime claimedAt, LocalDateTime createdAt, LocalDateTime resolvedAt,
        String description, String responseText, ReplacementCause cause, UUID replacementOrderId,
        List<String> evidenceUrls, List<ComplaintItemRequest> items,
        String orderCode, String customerName) {}