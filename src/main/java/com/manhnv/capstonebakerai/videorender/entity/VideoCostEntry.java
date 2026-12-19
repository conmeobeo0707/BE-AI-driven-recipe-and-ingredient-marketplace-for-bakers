package com.manhnv.capstonebakerai.videorender.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One thing Shotstack charged for (or a library clip that was reused for free). Kept when the recipe or the render
 * is deleted: the credits are spent all the same.
 */
@Entity
@Table(name = "video_cost_entries", indexes = {
        @Index(name = "idx_video_cost_entries_created_at", columnList = "created_at"),
        @Index(name = "idx_video_cost_entries_render_id", columnList = "render_id")})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VideoCostEntry {
    /** Voice-over of a video. */
    public static final String VOICE = "VOICE";
    /** A clip generated for the library. */
    public static final String CLIP = "CLIP";
    /** A library clip the video needed and did not pay for. */
    public static final String REUSED_CLIP = "REUSED_CLIP";
    /** The final render. */
    public static final String RENDER = "RENDER";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 16)
    private String type;

    /** Estimated from Shotstack's quote; null when the price could not be read. */
    @Column(precision = 12, scale = 4)
    private BigDecimal credits;

    /** What was paid for (Shotstack's generation or render id), so it is never counted twice. */
    @Column(nullable = false, unique = true)
    private String reference;

    /** {@code recipe_video_renders.id}; null for clips made for the library itself, not for a video. */
    @Column(name = "render_id")
    private UUID renderId;

    @Column(name = "recipe_id")
    private UUID recipeId;

    @Column(name = "recipe_title", length = 500)
    private String recipeTitle;

    /** Who asked for the video. */
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
