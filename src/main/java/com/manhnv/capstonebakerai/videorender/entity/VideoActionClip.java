package com.manhnv.capstonebakerai.videorender.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * One AI-generated clip of a baking action (e.g. whisk_eggs) seen from one camera angle (variant).
 * Generated once, stored on R2 and reused by every recipe video whose steps show that action.
 */
@Entity
@Table(name = "video_action_clips", uniqueConstraints = @UniqueConstraint(
        name = "uk_video_action_clips_code_variant", columnNames = {"action_code", "variant"}),
        indexes = @Index(name = "idx_video_action_clips_status", columnList = "status"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VideoActionClip {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "action_code", nullable = false, length = 64)
    private String actionCode;

    @Column(nullable = false)
    private int variant;

    /** Angle-less description of the action, shared by all variants of the code. */
    @Column(name = "base_prompt", nullable = false, columnDefinition = "TEXT")
    private String basePrompt;

    /** Exact prompt sent to the AI model for this variant. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;

    /** PENDING (being generated), DONE (url set; with an error message when making it again failed) or FAILED. */
    @Column(nullable = false, length = 16)
    private String status;

    /**
     * Seconds the clip was generated for, chosen by the voice-over script of the video that first needed it;
     * null for clips made before lengths varied (they used {@code app.video-clip.length-seconds}).
     */
    @Column(name = "length_seconds")
    private Integer lengthSeconds;

    @Column(name = "generation_id", length = 128)
    private String generationId;

    @Column(length = 2048)
    private String url;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
