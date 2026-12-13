package com.manhnv.capstonebakerai.report.repository;

import com.manhnv.capstonebakerai.order.entity.Order;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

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
