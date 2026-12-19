package com.manhnv.capstonebakerai.videorender.repository;

import com.manhnv.capstonebakerai.videorender.entity.VideoCostEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface VideoCostEntryRepository extends JpaRepository<VideoCostEntry, UUID> {

    boolean existsByReference(String reference);

    Optional<VideoCostEntry> findByReference(String reference);

    @Transactional
    void deleteByReference(String reference);
}
