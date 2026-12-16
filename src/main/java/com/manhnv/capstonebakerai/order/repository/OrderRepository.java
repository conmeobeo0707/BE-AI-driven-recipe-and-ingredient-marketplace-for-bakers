package com.manhnv.capstonebakerai.order.repository;

import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.enums.OrderType;
import com.manhnv.capstonebakerai.report.dto.response.RevenueMonthRow;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    boolean existsByCode(String code);

    /** Whether the customer has an order in one of these statuses (preview of the first-order bonus). */
    boolean existsByCustomer_IdAndStatusIn(UUID customerId, Collection<OrderStatus> statuses);

    /**
     * Whether the customer has another order in one of these statuses placed before the given one (same
     * creation time: the smaller id counts as earlier). Decides which order gets the first-order bonus.
     */
    @Query("""
            select count(o) > 0 from Order o
            where o.customer.id = :customerId and o.id <> :orderId and o.status in :statuses
              and (o.createdAt < :placedAt or (o.createdAt = :placedAt and o.id < :orderId))
            """)
    boolean existsOrderPlacedBefore(@Param("customerId") UUID customerId, @Param("orderId") UUID orderId,
                                    @Param("placedAt") LocalDateTime placedAt,
                                    @Param("statuses") Collection<OrderStatus> statuses);

    @EntityGraph(attributePaths = {"items", "customer"})
    Optional<Order> findWithItemsById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);

    List<Order> findByStatusAndTypeAndDeliveredAtGreaterThanEqualAndDeliveredAtLessThan(
            OrderStatus status, OrderType type, LocalDateTime from, LocalDateTime to);

    long countByStatusIn(Collection<OrderStatus> statuses);

    @Query("""
    select new com.manhnv.capstonebakerai.report.dto.response.RevenueMonthRow(
        extract(year from o.deliveredAt),
        extract(month from o.deliveredAt),
        count(o),
        sum(o.productsPrice),
        sum(o.discountAmount + o.voucherDiscountAmount),
        sum(o.revenue))
    from Order o
    where o.status = :status
        and o.type = :type
      and o.deliveredAt >= :from and o.deliveredAt < :to
    group by extract(year from o.deliveredAt), extract(month from o.deliveredAt)
    """)
    List<RevenueMonthRow> revenueByMonth(@Param("status") OrderStatus status,
                                         @Param("type") OrderType type,
                                         @Param("from") LocalDateTime from,
                                         @Param("to") LocalDateTime to);
}
