package com.manhnv.capstonebakerai.warehouse.repository;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.UUID;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
public interface StockInNoteRepository extends JpaRepository<StockInNote, UUID>, JpaSpecificationExecutor<StockInNote> {
    java.util.Optional<StockInNote> findByCodeIgnoreCase(String code);
    boolean existsByCode(String code);
    boolean existsBySupplierId(UUID supplierId);
    Page<StockInNote> findByStatus(NoteStatus status, Pageable pageable);
    Page<StockInNote> findBySupplierId(UUID supplierId, Pageable pageable);
    Page<StockInNote> findBySupplierIdAndStatus(UUID supplierId, NoteStatus status, Pageable pageable);
    long countByStatus(NoteStatus status);
    @Query("select coalesce(sum(n.debtAmount), 0) from StockInNote n where n.status <> :excludedStatus")
    BigDecimal sumDebtAmountExcludingStatus(@Param("excludedStatus") NoteStatus excludedStatus);

    // Same filter as ManagerDashboardRepository.findSupplierDebts (status = 'COMPLETED'). debt_amount is never
    // negative, so summing it here equals the sum of that query's rows that keep debt_amount > 0.
    @Query(value = """
            select coalesce(sum(n.total_amount), 0) as totalAmount,
                   coalesce(sum(n.paid_amount), 0) as paidAmount,
                   coalesce(sum(n.debt_amount), 0) as debtAmount
            from stock_in_notes n
            where n.status = 'COMPLETED'
            """, nativeQuery = true)
    CompletedDebtTotals sumCompletedDebtTotals();

    interface CompletedDebtTotals {
        BigDecimal getTotalAmount();
        BigDecimal getPaidAmount();
        BigDecimal getDebtAmount();
    }
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select n from StockInNote n where n.noteId=:id")
    Optional<StockInNote> lockById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from StockInNote n where n.supplierId = :supplierId and n.noteId in :noteIds and n.status = :status order by n.noteId")
    List<StockInNote> lockBySupplierAndNoteIdsAndStatus(@Param("supplierId") UUID supplierId,
            @Param("noteIds") Collection<UUID> noteIds, @Param("status") NoteStatus status);
}
