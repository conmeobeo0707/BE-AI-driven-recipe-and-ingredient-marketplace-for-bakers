package com.manhnv.capstonebakerai.videorender.repository;

import com.manhnv.capstonebakerai.videorender.entity.VideoDishLook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VideoDishLookRepository extends JpaRepository<VideoDishLook, String> {
    List<VideoDishLook> findAllByOrderByCreatedAtDesc();
}
