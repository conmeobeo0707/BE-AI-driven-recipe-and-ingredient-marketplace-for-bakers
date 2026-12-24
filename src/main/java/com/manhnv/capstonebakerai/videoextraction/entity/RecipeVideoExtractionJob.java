package com.manhnv.capstonebakerai.videoextraction.entity;

import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "recipe_video_extraction_job",
        uniqueConstraints = @UniqueConstraint(name = "uk_recipe_video_extraction_job_active_key", columnNames = "active_key"),
        indexes = {
                @Index(name = "idx_recipe_video_extraction_job_user", columnList = "user_id"),
                @Index(name = "idx_recipe_video_extraction_job_status_created", columnList = "status, created_at"),
                @Index(name = "idx_recipe_video_extraction_job_recipe", columnList = "recipe_id")
        })
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeVideoExtractionJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "media_id", nullable = false, updatable = false)
    private UUID mediaId;

    @Column(name = "active_key", length = 80)
    private String activeKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RecipeVideoExtractionJobStatus status;

    @Column(name = "ai_usage_id")
    private UUID aiUsageId;

    @Column(name = "recipe_id")
    private UUID recipeId;

    @Column(name = "error_code", length = 60)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** When the job left the queue; null while it waits and for jobs that started before this was stored. */
    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    /** Quality of the saved recipe as JSON, written with SUCCEEDED; null for older jobs and deleted recipes. */
    @Column(name = "quality", columnDefinition = "TEXT")
    private String quality;
}
