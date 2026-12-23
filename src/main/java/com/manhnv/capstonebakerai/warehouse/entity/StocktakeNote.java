package com.manhnv.capstonebakerai.warehouse.entity;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import tools.jackson.databind.annotation.JsonSerialize;

import com.manhnv.capstonebakerai.warehouse.enums.StocktakeStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Table(name = "stocktake_notes")
@Getter @Setter @NoArgsConstructor
public class StocktakeNote {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "note_id")
    private UUID noteId;
    @Column(nullable = false, unique = true, length = 100)
    private String code;
    @Column(name = "stocktake_date", nullable = false)
    @JsonSerialize(converter = VnTime.UtcToVn.class)
    private LocalDateTime stocktakeDate;
    @Column(name = "handle_by")
    private UUID handleBy;
    @Column(name = "created_by")
    private UUID createdBy;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, columnDefinition = "stocktake_status_enum")
    private StocktakeStatus status = StocktakeStatus.DRAFT;
    @Column(name = "counts_submitted_at")
    @JsonSerialize(converter = VnTime.UtcToVn.class)
    private LocalDateTime countsSubmittedAt;

    @Column(name = "review_required")
    private Boolean reviewRequired;
    @Column(name = "reviewed_by")
    private UUID reviewedBy;
    @Column(name = "reviewed_at")
    @JsonSerialize(converter = VnTime.UtcToVn.class)
    private LocalDateTime reviewedAt;
    @Column(name = "review_return_reason", length = 1000)
    private String reviewReturnReason;

    // PostgreSQL's existing enum stores DRAFT until the stocktake is closed.
    public StocktakeStatus getStatus() {
        if (status != StocktakeStatus.DRAFT) return status;
        if (countsSubmittedAt != null) {
            return Boolean.TRUE.equals(reviewRequired) && reviewedAt == null
                    ? StocktakeStatus.PENDING_REVIEW : StocktakeStatus.PENDING_DISPOSAL;
        }
        return handleBy == null ? StocktakeStatus.DRAFT : StocktakeStatus.ASSIGNED;
    }

    @Column(name = "updated_at")
    @JsonSerialize(converter = VnTime.UtcToVn.class)
    private LocalDateTime updatedAt = VnTime.nowUtc();
    @Column(name = "created_at", updatable = false)
    @JsonSerialize(converter = VnTime.UtcToVn.class)
    private LocalDateTime createdAt = VnTime.nowUtc();
}
