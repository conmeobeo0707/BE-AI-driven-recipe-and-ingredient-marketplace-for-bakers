package com.manhnv.capstonebakerai.customer.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "customer_allergens")
@IdClass(CustomerAllergenId.class)
@Getter
@Setter
@NoArgsConstructor
public class CustomerAllergen {

    @Id
    @Column(name = "customer_id")
    private UUID customerId;

    @Id
    @Column(name = "allergen_id")
    private UUID allergenId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public CustomerAllergen(UUID customerId, UUID allergenId) {
        this.customerId = customerId;
        this.allergenId = allergenId;
        this.createdAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
