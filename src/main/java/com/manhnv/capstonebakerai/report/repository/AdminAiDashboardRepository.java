package com.manhnv.capstonebakerai.report.repository;

import com.manhnv.capstonebakerai.loyalty.entity.AiUsage;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface AdminAiDashboardRepository extends Repository<AiUsage, UUID> {

    @Query(value = """
            select cast(a.used_at at time zone 'Asia/Ho_Chi_Minh' as date) as usage_date,
                   count(*) filter (where a.feature = 'INGREDIENT_IMAGE') as ingredient_image,
                   count(*) filter (where a.feature = 'RECIPE_VIDEO') as recipe_video
            from ai_usages a
            where a.used_at >= :from and a.used_at < :to
            group by 1
            order by 1
            """, nativeQuery = true)
    List<DailyUsage> findDailyUsage(@Param("from") Instant from, @Param("to") Instant to);

    // Active = signed in or renewed a session. A customer who used AI without a new session in the range is
    // added, so AI customers never outnumber active ones. refresh_tokens.created_at holds UTC without a zone.
    @Query(value = """
            with ai as (
                select distinct customer_id from ai_usages where used_at >= :from and used_at < :to
            )
            select (select count(*) from ai) as ai_customers,
                   (select count(*) from (
                        select c.id
                        from refresh_tokens t join customers c on c.user_id = t.user_id
                        where t.created_at >= :fromUtc and t.created_at < :toUtc
                        union
                        select customer_id from ai
                    ) active) as active_customers
            """, nativeQuery = true)
    CustomerCounts countCustomers(@Param("from") Instant from, @Param("to") Instant to,
                                  @Param("fromUtc") LocalDateTime fromUtc, @Param("toUtc") LocalDateTime toUtc);

    // Some jobs have no AI usage, hence the left join and the fallback to the job's own time.
    String FINISHED_VIDEO_JOBS = """
            from recipe_video_extraction_job j
            left join ai_usages a on a.id = j.ai_usage_id
            where j.status in ('SUCCEEDED', 'FAILED')
                and coalesce(a.used_at, j.created_at at time zone 'UTC') >= :from
                and coalesce(a.used_at, j.created_at at time zone 'UTC') < :to
            """;

    @Query(value = """
            select count(*) filter (where j.status = 'SUCCEEDED') as succeeded,
                   count(*) filter (where j.status = 'FAILED') as failed,
                   cast(percentile_cont(0.5) within group (order by extract(epoch from (j.finished_at - j.created_at)))
                       filter (where j.status = 'SUCCEEDED') as numeric) as median_seconds
            """ + FINISHED_VIDEO_JOBS, nativeQuery = true)
    VideoOutcome findVideoOutcome(@Param("from") Instant from, @Param("to") Instant to);

    @Query(value = "select j.error_code, count(*) as total " + FINISHED_VIDEO_JOBS + """
                and j.status = 'FAILED'
            group by j.error_code
            order by total desc, j.error_code
            """, nativeQuery = true)
    List<ErrorTotal> findVideoErrors(@Param("from") Instant from, @Param("to") Instant to);

    @Query(value = """
            select count(*) filter (where a.status <> 'REFUNDED_ERROR') as succeeded,
                   count(*) filter (where a.status = 'REFUNDED_ERROR') as failed
            from ai_usages a
            where a.feature = 'INGREDIENT_IMAGE' and a.used_at >= :from and a.used_at < :to
            """, nativeQuery = true)
    ImageOutcome findImageOutcome(@Param("from") Instant from, @Param("to") Instant to);

    @Query(value = """
            select cast(i.occurred_at at time zone 'Asia/Ho_Chi_Minh' as date) as interaction_date,
                   count(*) filter (where i.interaction_type = 'VIEW' and i.recomm_id is not null) as recommended_views,
                   count(*) filter (where i.interaction_type = 'VIEW' and i.recomm_id is null) as other_views,
                   count(*) filter (where i.interaction_type = 'BOOKMARK' and i.recomm_id is not null) as recommended_bookmarks,
                   count(*) filter (where i.interaction_type = 'BOOKMARK') as bookmarks
            from recipe_interactions i
            where i.interaction_type in ('VIEW', 'BOOKMARK') and i.occurred_at >= :from and i.occurred_at < :to
            group by 1
            order by 1
            """, nativeQuery = true)
    List<DailyInteractions> findDailyInteractions(@Param("from") Instant from, @Param("to") Instant to);

    // Counts customers, not uses. Uses refunded for an error gave the customer nothing, so they are left out.
    @Query(value = """
            select count(distinct u.customer_id) as ai_customers,
                   count(distinct u.customer_id) filter (where u.purchased) as purchased_customers
            from (
                select a.customer_id,
                       exists (
                           select 1 from orders o
                           where o.customer_id = a.customer_id and o.order_type = 'NORMAL' and o.status = 'DELIVERED'
                               and o.created_at at time zone 'UTC' >= a.used_at
                               and o.created_at at time zone 'UTC' < a.used_at + :windowDays * interval '1 day'
                       ) as purchased
                from ai_usages a
                where a.status <> 'REFUNDED_ERROR' and a.used_at >= :from and a.used_at < :to
            ) u
            """, nativeQuery = true)
    ConversionCounts countConversion(@Param("from") Instant from, @Param("to") Instant to,
                                     @Param("windowDays") long windowDays);

    interface ConversionCounts {
        long getAiCustomers();
        long getPurchasedCustomers();
    }

    interface DailyUsage {
        LocalDate getUsageDate();
        long getIngredientImage();
        long getRecipeVideo();
    }

    interface CustomerCounts {
        long getAiCustomers();
        long getActiveCustomers();
    }

    interface VideoOutcome {
        long getSucceeded();
        long getFailed();
        BigDecimal getMedianSeconds();
    }

    interface ErrorTotal {
        String getErrorCode();
        long getTotal();
    }

    interface ImageOutcome {
        long getSucceeded();
        long getFailed();
    }

    interface DailyInteractions {
        LocalDate getInteractionDate();
        long getRecommendedViews();
        long getOtherViews();
        long getRecommendedBookmarks();
        long getBookmarks();
    }
}
