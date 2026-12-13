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

public interface ManagerDashboardRepository extends Repository<Order, UUID> {

    // Order items keep a snapshot of the product name, used when the product no longer exists.
    @Query(value = """
            select s.product_id,
                   coalesce(p.name, s.snapshot_name) as name,
                   c.category_name,
                   p.img_url as image_url,
                   s.order_count,
                   s.base_quantity,
                   (select pu.unit_name from product_units pu
                    where pu.product_id = s.product_id and pu.is_base = true
                    order by pu.status, pu.unit_id limit 1) as base_unit_name,
                   s.revenue
            from (
                select i.product_id,
                       max(i.product_name) as snapshot_name,
                       count(distinct o.id) as order_count,
                       sum(i.quantity * coalesce(u.conversion_factor, 1)) as base_quantity,
                       sum(i.line_total) as revenue
                from order_items i
                join orders o on o.id = i.order_id
                left join product_units u on u.unit_id = i.product_unit_id
                where o.order_type = 'NORMAL' and o.status = 'DELIVERED'
                    and o.delivered_at >= :from and o.delivered_at < :to
                group by i.product_id
                order by revenue desc, i.product_id
                limit :limit
            ) s
            left join products p on p.product_id = s.product_id
            left join product_categories c on c.product_category_id = p.category_id
            order by s.revenue desc, s.product_id
            """, nativeQuery = true)
    List<TopProductRow> findTopProducts(@Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to,
                                        @Param("limit") int limit);

    // The low stock rule matches ProductRepository.findLowStockProducts.
    @Query(value = """
            select
                (select count(*) from products
                    where is_combo = false and status <> 'DISCONTINUE' and stock_quantity <= min_stock) as low_stock_count,
                coalesce(sum(l.current_quantity * l.unit_cost), 0) as stock_value,
                coalesce(sum(l.current_quantity * l.unit_cost) filter (where l.expiry_date < :today), 0) as expired_value,
                coalesce(sum(l.current_quantity * l.unit_cost)
                    filter (where l.expiry_date between :today and :expiringUntil), 0) as expiring_value
            from stock_lot l
            where l.current_quantity > 0 and l.status in ('STORAGE', 'EXPIRED')
            """, nativeQuery = true)
    InventoryTotals findInventoryTotals(@Param("today") LocalDate today,
                                        @Param("expiringUntil") LocalDate expiringUntil);

    // Sales come from stock-out notes, not order items, so products sold inside a combo count as sold.
    @Query(value = """
            select p.product_id, p.name, stock.quantity, stock.stock_value, stock.nearest_expiry, sold.last_sold_at
            from (
                select l.product_id,
                       sum(l.current_quantity) as quantity,
                       sum(l.current_quantity * l.unit_cost) as stock_value,
                       min(l.expiry_date) as nearest_expiry
                from stock_lot l
                where l.current_quantity > 0 and l.status in ('STORAGE', 'EXPIRED')
                group by l.product_id
            ) stock
            join products p on p.product_id = stock.product_id
            left join (
                select i.product_id, max(n.created_at) as last_sold_at
                from stock_out_item i join stock_out_notes n on n.note_id = i.note_id
                where n.type = 'SALE' and n.status = 'COMPLETED'
                group by i.product_id
            ) sold on sold.product_id = stock.product_id
            where sold.last_sold_at is null or sold.last_sold_at < :soldBefore
            order by stock.stock_value desc, p.product_id
            limit :limit
            """, nativeQuery = true)
    List<SlowItemRow> findSlowItems(@Param("soldBefore") LocalDateTime soldBefore, @Param("limit") int limit);

    interface TopProductRow {
        UUID getProductId();
        String getName();
        String getCategoryName();
        String getImageUrl();
        long getOrderCount();
        BigDecimal getBaseQuantity();
        String getBaseUnitName();
        BigDecimal getRevenue();
    }

    interface InventoryTotals {
        long getLowStockCount();
        BigDecimal getStockValue();
        BigDecimal getExpiredValue();
        BigDecimal getExpiringValue();
    }

    interface SlowItemRow {
        UUID getProductId();
        String getName();
        BigDecimal getQuantity();
        BigDecimal getStockValue();
        LocalDate getNearestExpiry();
        LocalDateTime getLastSoldAt();
    }
}
