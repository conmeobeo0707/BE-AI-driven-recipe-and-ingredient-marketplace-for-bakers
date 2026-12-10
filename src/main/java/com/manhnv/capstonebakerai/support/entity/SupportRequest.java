package com.manhnv.capstonebakerai.support.entity;

import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import com.manhnv.capstonebakerai.support.enums.RequestReason;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.enums.RequestType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "support_requests", indexes = {
        @Index(name = "idx_support_order", columnList = "order_id"),
        @Index(name = "idx_support_status", columnList = "status")})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupportRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private RequestType type;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30)
    private RequestReason reason;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private RequestStatus status;

    private String bankName;
    private String accountNumber;
    private String accountHolder;

    @Column(precision = 19, scale = 2)
    private BigDecimal refundAmount;

    private UUID claimedBy;
    private LocalDateTime claimedAt;

    @Column(length = 500)
    private String rejectReason;

    @Column(length = 500)
    private String proofImageUrl;

    @Column(length = 1000)
    private String description;
    @Column(length = 1000)
    private String responseText;
    @Enumerated(EnumType.STRING) @Column(length = 30)
    private ReplacementCause cause;
    private UUID replacementOrderId;

    @ElementCollection @Builder.Default
    private List<String> evidenceUrls = new ArrayList<>();
    @ElementCollection @Builder.Default
    private List<ComplaintItem> items = new ArrayList<>();

    private LocalDateTime resolvedAt;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    }
