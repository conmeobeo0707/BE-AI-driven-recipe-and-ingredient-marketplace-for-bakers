package com.manhnv.capstonebakerai.recipe.unit.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "measurement_unit_aliases")
@Getter
@Setter
@NoArgsConstructor
public class MeasurementUnitAlias {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private MeasurementUnit unit;

    @Column(name = "alias", nullable = false, length = 50)
    private String alias;

    @Column(name = "normalized_alias", nullable = false, unique = true, length = 50)
    private String normalizedAlias;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
