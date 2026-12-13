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

    @Query(value = """
            select v.code, count(*) as order_count, sum(vu.discount_amount) as discount, sum(o.revenue) as revenue
            from voucher_usages vu
            join vouchers v on v.id = vu.voucher_id
            join orders o on o.id = vu.order_id
            where vu.status = 'USED' and o.order_type = 'NORMAL' and o.status = 'DELIVERED'
                and o.delivered_at >= :from and o.delivered_at < :to
            group by v.id, v.code
            order by discount desc, v.code
            """, nativeQuery = true)
    List<VoucherRow> findVoucherDiscounts(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query(value = """
            select u.id as user_id, u.full_name,
                   count(*) as order_count,
                   count(*) filter (where o.discount_amount > 0) as discounted_orders,
                   sum(o.discount_amount) as discount,
                   sum(o.products_price) as goods_value
            from orders o join users u on u.id = o.created_by
            where u.role in ('STAFF', 'MANAGER') and o.order_type = 'NORMAL' and o.status = 'DELIVERED'
                and o.delivered_at >= :from and o.delivered_at < :to
            group by u.id, u.full_name
            order by discount desc, u.full_name, u.id
            """, nativeQuery = true)
    List<StaffDiscountRow> findStaffDiscounts(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query(value = """
            select count(*) as created,
                   count(*) filter (where status = 'CANCELLED') as cancelled,
                   count(*) filter (where status = 'RETURNED') as returned,
                   coalesce(sum(shipping_fee) filter (where status = 'RETURNED'), 0) as returned_shipping_fee
            from orders
            where order_type = 'NORMAL' and created_at >= :from and created_at < :to
            """, nativeQuery = true)
    OrderOutcome findOrderOutcome(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query(value = """
            select s.reason, s.cause,
                   count(*) as total,
                   count(*) filter (where s.status in ('PENDING', 'IN_PROGRESS')) as open,
                   cast(percentile_cont(0.5) within group (
                       order by extract(epoch from (s.resolved_at - s.created_at)) / 3600)
                       filter (where s.resolved_at >= s.created_at) as numeric) as median_hours
            from support_requests s
            where s.created_at >= :from and s.created_at < :to
            group by s.reason, s.cause
            order by total desc, s.reason, s.cause
            """, nativeQuery = true)
    List<RequestRow> findSupportRequests(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query(value = """
            select to_char(f.moment at time zone 'UTC' at time zone 'Asia/Ho_Chi_Minh', 'YYYY-MM') as flow_month,
                   sum(f.cash_in) as cash_in, sum(f.expenses) as expenses, sum(f.supplier_payments) as supplier_payments
            from (
                select created_at as moment, amount as cash_in, 0 as expenses, 0 as supplier_payments
                from receipt_vouchers
                union all
                select created_at, 0, amount, 0 from expense_vouchers where status = 'ACTIVE'
                union all
                select paid_at, 0, 0, amount from payments
                where type = 'SUPPLIER' and direction = 'OUT' and status = 'PAID'
            ) f
            where f.moment >= :from and f.moment < :to
            group by 1
            """, nativeQuery = true)
    List<CashFlowRow> findMonthlyCashFlow(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    // receipt_date is entered as Vietnamese local time (see StockInServiceImpl), so it needs no conversion.
    @Query(value = """
            select s.supplier_id, s.supplier_name as name, sum(n.debt_amount) as debt,
                   cast(min(n.receipt_date) as date) as oldest_receipt_date
            from stock_in_notes n join suppliers s on s.supplier_id = n.supplier_id
            where n.status = 'COMPLETED' and n.debt_amount > 0
            group by s.supplier_id, s.supplier_name
            order by debt desc, s.supplier_name, s.supplier_id
            """, nativeQuery = true)
    List<SupplierDebtRow> findSupplierDebts();

    interface VoucherRow {
        String getCode();
        long getOrderCount();
        BigDecimal getDiscount();
        BigDecimal getRevenue();
    }

    interface StaffDiscountRow {
        UUID getUserId();
        String getFullName();
        long getOrderCount();
        long getDiscountedOrders();
        BigDecimal getDiscount();
        BigDecimal getGoodsValue();
    }

    interface OrderOutcome {
        long getCreated();
        long getCancelled();
        long getReturned();
        BigDecimal getReturnedShippingFee();
    }

    interface RequestRow {
        String getReason();
        String getCause();
        long getTotal();
        long getOpen();
        BigDecimal getMedianHours();
    }

    interface CashFlowRow {
        String getFlowMonth();
        BigDecimal getCashIn();
        BigDecimal getExpenses();
        BigDecimal getSupplierPayments();
    }

    interface SupplierDebtRow {
        UUID getSupplierId();
        String getName();
        BigDecimal getDebt();
        LocalDate getOldestReceiptDate();
    }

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
