package com.manhnv.capstonebakerai.product.entities;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "product_wholesale_discount_tiers", uniqueConstraints =
        @UniqueConstraint(name = "uk_product_wholesale_tier_quantity", columnNames = {"product_id", "min_base_quantity"}))
@Check(name = "ck_product_wholesale_tier_bounds",
        constraints = "min_base_quantity > 0 and discount_percent > 0 and discount_percent < 100")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductWholesaleDiscountTier {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_product_wholesale_tier_product"))
    private Product product;

    @Column(name = "min_base_quantity", nullable = false, precision = 10, scale = 2)
    private BigDecimal minBaseQuantity;

    @Setter
    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent;

    public ProductWholesaleDiscountTier(Product product, BigDecimal minBaseQuantity, BigDecimal discountPercent) {
        this.product = product;
        this.minBaseQuantity = minBaseQuantity;
        this.discountPercent = discountPercent;
    }
}
