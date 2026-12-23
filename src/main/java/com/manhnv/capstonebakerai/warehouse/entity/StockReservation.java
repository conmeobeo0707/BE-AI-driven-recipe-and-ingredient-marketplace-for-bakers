package com.manhnv.capstonebakerai.warehouse.entity;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.warehouse.enums.StockReservationStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "stock_reservations", indexes =
        @Index(name = "idx_stock_reservations_status_expiry", columnList = "status, expires_at"))
@Getter
@Setter
public class StockReservation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "reservation_id")
    private UUID reservationId;

    @Column(name = "order_id", nullable = false, unique = true)
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StockReservationStatus status = StockReservationStatus.ACTIVE;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = VnTime.nowUtc();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = VnTime.nowUtc();
}
