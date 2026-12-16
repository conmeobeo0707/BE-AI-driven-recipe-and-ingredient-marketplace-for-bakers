package com.manhnv.capstonebakerai.shipment.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.service.OrderService;
import com.manhnv.capstonebakerai.shipment.dto.request.ShipmentWebhookRequest;
import com.manhnv.capstonebakerai.shipment.entity.Shipment;
import com.manhnv.capstonebakerai.shipment.enums.GoshipStatusCode;
import com.manhnv.capstonebakerai.shipment.enums.ShipmentStatus;
import com.manhnv.capstonebakerai.shipment.exception.ShipmentErrorCode;
import com.manhnv.capstonebakerai.shipment.repository.ShipmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ShipmentWebhookServiceImpl implements ShipmentWebhookService{

    private final ShipmentRepository shipmentRepository;
    private final OrderService orderService;

    @Value("${shipping.webhook-secret}")
    private String webhookSecret;

    @Override
    @Transactional
    public void handle(ShipmentWebhookRequest request) {

        Shipment shipment = shipmentRepository.findByExternalId(request.externalId())
                .orElseThrow(() -> new AppException(ShipmentErrorCode.SHIPMENT_NOT_FOUND));

        if (Set.of(ShipmentStatus.DELIVERED, ShipmentStatus.RETURNED, ShipmentStatus.CANCELLED).contains(shipment.getStatus())) return;

        ShipmentStatus next = GoshipStatusCode.toShipmentStatus(request.statusCode())
                .orElse(null);
        if (next == null || shipment.getStatus() == next) {
            return;
        }

        shipment.setStatus(next);
        if (next == ShipmentStatus.IN_TRANSIT) shipment.setShippedAt(LocalDateTime.now());
        if (next == ShipmentStatus.DELIVERED) shipment.setDeliveredAt(LocalDateTime.now());
        shipmentRepository.save(shipment);

        OrderStatus target = switch (next) {
            case PICKING -> OrderStatus.READY_TO_SHIP;
            case IN_TRANSIT -> OrderStatus.SHIPPING;
            case DELIVERED -> OrderStatus.DELIVERED;
            case RETURNED -> OrderStatus.RETURNED;
            default -> null; // PENDING, FAILED, CANCELLED
        };
        if (target != null) {
            orderService.syncStatusFromShipment(shipment.getOrder().getId(), target);
        }
    }
}
