package com.manhnv.capstonebakerai.videorender.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** How a dish looks in the clip library (e.g. chocolate_brownie), so every clip of it is made alike. */
@Entity
@Table(name = "video_dish_looks")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VideoDishLook {
    @Id
    @Column(length = 64)
    private String code;

    @Column(nullable = false, length = 500)
    private String raw;

    @Column(nullable = false, length = 500)
    private String finished;

    @Column(nullable = false, length = 500)
    private String vessel;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
