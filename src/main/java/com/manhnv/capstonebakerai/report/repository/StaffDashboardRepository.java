package com.manhnv.capstonebakerai.report.repository;

import com.manhnv.capstonebakerai.order.entity.Order;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface StaffDashboardRepository extends Repository<Order, UUID> {

    // Stocktakes stay DRAFT in the database until they are closed; ASSIGNED is derived from handle_by
    // and counts_submitted_at (see StocktakeNote.getStatus).
    @Query(value = """
            select
                (select count(*) from orders where status = 'PENDING') as order_confirm,
                (select count(*) from orders where status in ('CONFIRMED', 'READY_TO_SHIP')) as order_ship,
                (select count(*) from shipments where status in ('FAILED', 'LOST', 'RETURNING')) as shipment_issue,
                (select count(*) from request_quote where status = 'PENDING') as quote_claim,
                (select count(*) from request_quote
                    where status = 'IN_PROGRESS' and handled_by = :userId) as quote_handle,
                (select count(*) from stocktake_notes
                    where status = 'DRAFT' and handle_by = :userId and counts_submitted_at is null) as stocktake_count,
                (select count(*) from stock_out_notes
                    where type = 'DISPOSAL' and status = 'PENDING'
                        and approved_at is not null and started_at is null) as disposal_start,
                (select count(*) from stock_out_notes
                    where type = 'DISPOSAL' and status = 'PENDING'
                        and started_at is not null and started_by = :userId) as disposal_finish,
                (select count(*) from stock_in_notes where status = 'PENDING') as stock_in_complete
            """, nativeQuery = true)
    WorkCounts countWork(@Param("userId") UUID userId);

    @Query(value = """
            with lot as (
                select l.expiry_date,
                       exists (
                           select 1 from stock_out_item i join stock_out_notes n on n.note_id = i.note_id
                           where i.lot_id = l.lot_id and n.type = 'DISPOSAL' and n.status = 'PENDING'
                       ) as has_disposal
                from stock_lot l
                where l.current_quantity > 0 and l.status in ('STORAGE', 'EXPIRED') and l.expiry_date is not null
            )
            select count(*) filter (where expiry_date < :today and not has_disposal) as expired_without_disposal,
                   count(*) filter (where expiry_date < :today and has_disposal) as expired_pending_disposal,
                   count(*) filter (where expiry_date >= :today and expiry_date <= :urgentUntil) as urgent,
                   count(*) filter (where expiry_date > :urgentUntil and expiry_date <= :soonUntil) as soon,
                   count(*) filter (where expiry_date > :soonUntil and expiry_date <= :watchUntil) as watch
            from lot
            """, nativeQuery = true)
    ExpiryCounts countLotsByExpiry(@Param("today") LocalDate today,
                                   @Param("urgentUntil") LocalDate urgentUntil,
                                   @Param("soonUntil") LocalDate soonUntil,
                                   @Param("watchUntil") LocalDate watchUntil);

    // Quantities are in the product's base unit. Sales come from stock-out notes, so combos are included.
    @Query(value = """
            select p.product_id, p.name, p.stock_quantity as stock, p.min_stock,
                   (select pu.unit_name from product_units pu
                    where pu.product_id = p.product_id and pu.is_base = true
                    order by pu.status, pu.unit_id limit 1) as unit_name,
                   coalesce(sold.quantity, 0) as sold_quantity
            from products p
            left join (
                select i.product_id, sum(i.quantity) as quantity
                from stock_out_item i join stock_out_notes n on n.note_id = i.note_id
                where n.type = 'SALE' and n.status = 'COMPLETED' and n.created_at >= :soldFrom
                group by i.product_id
            ) sold on sold.product_id = p.product_id
            where p.is_combo = false and p.status <> 'DISCONTINUE'
                and (p.stock_quantity <= p.min_stock
                    or p.stock_quantity * :windowDays <= sold.quantity * :daysLeft)
            order by p.stock_quantity / nullif(sold.quantity, 0) nulls last, p.name, p.product_id
            limit :limit
            """, nativeQuery = true)
    List<RestockRow> findProductsToRestock(@Param("soldFrom") LocalDateTime soldFrom,
                                           @Param("windowDays") int windowDays,
                                           @Param("daysLeft") int daysLeft,
                                           @Param("limit") int limit);

    // Confirming receipt writes a DELIVERED to DELIVERED row, so only real status changes are read.
    @Query(value = """
            select cast(h.created_at at time zone 'UTC' at time zone 'Asia/Ho_Chi_Minh' as date) as flow_date,
                   count(distinct h.order_id) filter (where h.to_status = 'PENDING') as incoming,
                   count(distinct h.order_id) filter (where h.to_status = 'CONFIRMED') as confirmed
            from order_histories h
            where h.to_status in ('PENDING', 'CONFIRMED') and h.from_status is distinct from h.to_status
                and h.created_at >= :from and h.created_at < :to
            group by 1
            """, nativeQuery = true)
    List<DailyFlow> findDailyFlow(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    // A step that ends before it starts was written by machines in different time zones and is left out.
    @Query(value = """
            with moment as (
                select order_id,
                       min(created_at) filter (where to_status = 'PENDING') as pending_at,
                       min(created_at) filter (where to_status = 'CONFIRMED') as confirmed_at,
                       min(created_at) filter (where to_status = 'SHIPPING') as shipping_at,
                       min(created_at) filter (where to_status = 'DELIVERED') as delivered_at
                from order_histories
                group by order_id
            ),
            step as (
                select 'CONFIRM' as step_key, pending_at as started_at, confirmed_at as finished_at from moment
                union all
                select 'PREPARE', confirmed_at, shipping_at from moment
                union all
                select 'DELIVERY', shipping_at, delivered_at from moment
            )
            select step_key,
                   count(*) as order_count,
                   cast(percentile_cont(0.5) within group (
                       order by extract(epoch from (finished_at - started_at)) / 60) as numeric) as median_minutes
            from step
            where finished_at >= started_at and finished_at >= :from and finished_at < :to
            group by step_key
            """, nativeQuery = true)
    List<StepTime> findStepTimes(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    interface DailyFlow {
        LocalDate getFlowDate();
        long getIncoming();
        long getConfirmed();
    }

    interface StepTime {
        String getStepKey();
        long getOrderCount();
        BigDecimal getMedianMinutes();
    }

    interface ExpiryCounts {
        long getExpiredWithoutDisposal();
        long getExpiredPendingDisposal();
        long getUrgent();
        long getSoon();
        long getWatch();
    }

    interface RestockRow {
        UUID getProductId();
        String getName();
        BigDecimal getStock();
        BigDecimal getMinStock();
        String getUnitName();
        BigDecimal getSoldQuantity();
    }

    interface WorkCounts {
        long getOrderConfirm();
        long getOrderShip();
        long getShipmentIssue();
        long getQuoteClaim();
        long getQuoteHandle();
        long getStocktakeCount();
        long getDisposalStart();
        long getDisposalFinish();
        long getStockInComplete();
    }
}
