package com.manhnv.capstonebakerai.videorender.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recipe_video_renders", indexes = @Index(name = "idx_recipe_video_renders_render_id", columnList = "render_id", unique = true))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeVideoRender {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "recipe_id", nullable = false)
    private UUID recipeId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "render_id", nullable = false, unique = true)
    private String renderId;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "video_url", length = 2048)
    private String videoUrl;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    /** Why the render FAILED, a {@code VideoRenderFailureCode} name; null unless FAILED. */
    @Column(name = "error_code", length = 64)
    private String errorCode;

    /**
     * The video plan (theme and per-step action clips) chosen when the render was requested, kept so a
     * render that waits for its AI clips (GENERATING_CLIPS, after PLANNING) can be built later with the same design.
     */
    @Column(name = "design_json", columnDefinition = "TEXT")
    private String designJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** When the render was sent to Shotstack (PROCESSING); its time limit is counted from here, not createdAt. */
    @Column(name = "processing_started_at")
    private Instant processingStartedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
