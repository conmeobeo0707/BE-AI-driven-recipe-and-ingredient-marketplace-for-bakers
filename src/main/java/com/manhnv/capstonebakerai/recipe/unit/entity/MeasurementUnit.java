package com.manhnv.capstonebakerai.recipe.unit.entity;

import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "measurement_units")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MeasurementUnit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @ColumnDefault("'PUBLISHED'")
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private CatalogStatus status = CatalogStatus.PUBLISHED;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;
}
