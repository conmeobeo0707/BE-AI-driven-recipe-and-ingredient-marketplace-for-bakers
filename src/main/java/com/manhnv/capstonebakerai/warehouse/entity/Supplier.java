package com.manhnv.capstonebakerai.warehouse.entity;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Table(name = "suppliers")
@Getter @Setter @NoArgsConstructor
public class Supplier {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "supplier_id")
    private UUID supplierId;
    @Column(name = "supplier_name", nullable = false, length = 255)
    private String supplierName;
    @Column(name = "phone_number", length = 20)
    private String phoneNumber;
    @Column(length = 100)
    private String email;
    @Column(columnDefinition = "text")
    private String address;
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void setCreationTime() { if (createdAt == null) createdAt = VnTime.nowUtc(); }
}
