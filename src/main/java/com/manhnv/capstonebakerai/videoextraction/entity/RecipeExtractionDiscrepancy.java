package com.manhnv.capstonebakerai.videoextraction.entity;

import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyCause;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "recipe_extraction_discrepancy",
        indexes = @Index(name = "idx_recipe_extraction_discrepancy_recipe", columnList = "recipe_id"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeExtractionDiscrepancy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_recipe_extraction_discrepancy_recipe"))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Recipe recipe;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipe_ingredient_id",
            foreignKey = @ForeignKey(name = "fk_recipe_extraction_discrepancy_recipe_ingredient"))
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private RecipeIngredient recipeIngredient;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private ExtractionDiscrepancyType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "cause", length = 30)
    private ExtractionDiscrepancyCause cause;

    @Column(name = "target_key", length = 20)
    private String targetKey;

    @Column(name = "stated_value", precision = 12, scale = 2)
    private BigDecimal statedValue;

    @Column(name = "computed_value", precision = 12, scale = 2)
    private BigDecimal computedValue;

    @Column(name = "evidence", columnDefinition = "TEXT")
    private String evidence;

    @Column(name = "message", nullable = false, columnDefinition = "TEXT")
    private String message;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
