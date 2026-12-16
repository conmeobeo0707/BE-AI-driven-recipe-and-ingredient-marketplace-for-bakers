package com.manhnv.capstonebakerai.support.repository;

import com.manhnv.capstonebakerai.support.entity.SupportRequest;
import com.manhnv.capstonebakerai.support.enums.RequestReason;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.enums.RequestType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupportRequestRepository extends JpaRepository<SupportRequest, UUID> {
    boolean existsByOrderIdAndTypeAndStatusNot(UUID orderId, RequestType type, RequestStatus status);
    List<SupportRequest> findByOrderIdOrderByCreatedAtDesc(UUID orderId);
    Page<SupportRequest> findByStatus(RequestStatus status, Pageable pageable);
    boolean existsByOrderIdAndReasonAndStatusNot(UUID orderId, RequestReason reason, RequestStatus status);
    boolean existsByOrderIdAndReasonAndStatusIn(UUID orderId, RequestReason reason, List<RequestStatus> statuses);
    Optional<SupportRequest> findByReplacementOrderId(UUID replacementOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from SupportRequest r where r.id = :id")
    Optional<SupportRequest> findByIdForUpdate(@Param("id") UUID id);
}
