package com.manhnv.capstonebakerai.report.repository;

import com.manhnv.capstonebakerai.customer.entity.Customer;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// users.created_at and refresh_tokens.created_at hold UTC without a time zone; ai_usages.used_at has one.
public interface AdminCustomerDashboardRepository extends Repository<Customer, UUID> {

    // Each step also requires every step before it, so the numbers never go up.
    @Query(value = """
            with cohort as (
                select c.is_confirmed as verified,
                       (exists (select 1 from ai_usages a where a.customer_id = c.id)
                        or exists (select 1 from recipe_interactions i where i.customer_id = c.id)) as engaged,
                       (select count(*) from orders o
                        where o.customer_id = c.id and o.order_type = 'NORMAL' and o.status = 'DELIVERED') as orders
                from customers c join users u on u.id = c.user_id
                where u.role = 'CUSTOMER' and u.created_at >= :from and u.created_at < :to
            )
            select count(*) as registered,
                   count(*) filter (where verified) as verified,
                   count(*) filter (where verified and engaged) as engaged,
                   count(*) filter (where verified and engaged and orders >= 1) as purchased,
                   count(*) filter (where verified and engaged and orders >= 2) as repurchased
            from cohort
            """, nativeQuery = true)
    FunnelCounts countFunnel(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query(value = """
            select cast(u.created_at at time zone 'UTC' at time zone 'Asia/Ho_Chi_Minh' as date) as registered_date,
                   count(*) as total,
                   count(*) filter (where c.is_confirmed) as verified
            from customers c join users u on u.id = c.user_id
            where u.role = 'CUSTOMER' and u.created_at >= :from and u.created_at < :to
            group by 1
            """, nativeQuery = true)
    List<DailyRegistrations> findDailyRegistrations(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    // Same meaning of "active" as AdminAiDashboardRepository.countCustomers.
    String ACTIVITY = """
            with activity as (
                select c.id as customer_id,
                       cast(t.created_at at time zone 'UTC' at time zone 'Asia/Ho_Chi_Minh' as date) as active_date
                from refresh_tokens t join customers c on c.user_id = t.user_id
                where t.created_at >= :fromUtc and t.created_at < :toUtc
                union
                select a.customer_id, cast(a.used_at at time zone 'Asia/Ho_Chi_Minh' as date)
                from ai_usages a
                where a.used_at >= :from and a.used_at < :to
            )
            """;

    @Query(value = ACTIVITY + "select active_date, count(*) as customers from activity group by active_date",
            nativeQuery = true)
    List<DailyActive> findDailyActive(@Param("from") Instant from, @Param("to") Instant to,
                                      @Param("fromUtc") LocalDateTime fromUtc, @Param("toUtc") LocalDateTime toUtc);

    @Query(value = ACTIVITY + "select count(distinct customer_id) from activity", nativeQuery = true)
    long countActive(@Param("from") Instant from, @Param("to") Instant to,
                     @Param("fromUtc") LocalDateTime fromUtc, @Param("toUtc") LocalDateTime toUtc);

    interface FunnelCounts {
        long getRegistered();
        long getVerified();
        long getEngaged();
        long getPurchased();
        long getRepurchased();
    }

    interface DailyRegistrations {
        LocalDate getRegisteredDate();
        long getTotal();
        long getVerified();
    }

    interface DailyActive {
        LocalDate getActiveDate();
        long getCustomers();
    }
}
