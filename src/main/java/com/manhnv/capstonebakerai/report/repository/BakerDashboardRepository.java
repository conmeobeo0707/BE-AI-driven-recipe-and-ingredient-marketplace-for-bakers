package com.manhnv.capstonebakerai.report.repository;

import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface BakerDashboardRepository extends Repository<Recipe, UUID> {

    // staff_recipe leaves out the PERSONAL recipes customers extract from videos.
    String STAFF_RECIPE = """
            with staff_recipe as (
                select r.id, r.title, r.status, r.created_at
                from recipe r join users u on u.id = r.user_id
                where u.role <> 'CUSTOMER' and (:all = true or r.user_id = :userId)
            )
            """;

    // The catalog counts (ingredients, tools, units) are shared work and ignore the scope.
    @Query(value = STAFF_RECIPE + """
            select
                (select count(*)
                    from comments c
                    join users author on author.id = c.user_id
                    join staff_recipe r on r.id = c.recipe_id
                    where c.parent_id is null and c.deleted = false
                        and author.role = 'CUSTOMER' and r.status = 'PUBLISHED'
                        and not exists (
                            select 1 from comments reply join users replier on replier.id = reply.user_id
                            where reply.parent_id = c.id and reply.deleted = false and replier.role <> 'CUSTOMER'
                        )) as unanswered_comment,
                (select count(*) from ingredients where status = 'AI_GENERATED') as ingredient_approval,
                (select count(*) from tools where status = 'AI_GENERATED') as tool_approval,
                (select count(*) from measurement_units where status = 'AI_GENERATED') as unit_approval,
                (select count(*) from ingredients i
                    where i.vegetarian_status = 'UNKNOWN' and exists (
                        select 1 from recipe_ingredients ri join recipe r on r.id = ri.recipe_id
                        where ri.ingredient_id = i.id and r.status = 'PUBLISHED'
                    )) as vegetarian_tag,
                (select count(*) from (
                    select distinct on (v.recipe_id) v.status
                    from recipe_video_renders v join staff_recipe r on r.id = v.recipe_id
                    order by v.recipe_id, v.created_at desc
                 ) latest where upper(latest.status) = 'FAILED') as video_failed,
                (select count(*) from staff_recipe
                    where status = 'DRAFT' and created_at < :draftBefore) as stale_draft
            """, nativeQuery = true)
    TodoCounts countTodo(@Param("userId") UUID userId,
                         @Param("all") boolean all,
                         @Param("draftBefore") LocalDateTime draftBefore);

    @Query(value = STAFF_RECIPE + """
            select cast(i.occurred_at at time zone 'Asia/Ho_Chi_Minh' as date) as interaction_date,
                   count(*) filter (where i.interaction_type = 'VIEW') as views,
                   count(*) filter (where i.interaction_type = 'BOOKMARK') as bookmarks
            from recipe_interactions i join staff_recipe r on r.id = i.recipe_id
            where i.occurred_at >= :from and i.occurred_at < :to
            group by 1
            """, nativeQuery = true)
    List<DailyEngagement> findDailyEngagement(@Param("userId") UUID userId, @Param("all") boolean all,
                                              @Param("from") Instant from, @Param("to") Instant to);

    @Query(value = STAFF_RECIPE + """
            select count(distinct i.customer_id)
            from recipe_interactions i join staff_recipe r on r.id = i.recipe_id
            where i.interaction_type = 'VIEW' and i.occurred_at >= :from and i.occurred_at < :to
            """, nativeQuery = true)
    long countViewers(@Param("userId") UUID userId, @Param("all") boolean all,
                      @Param("from") Instant from, @Param("to") Instant to);

    // Counts customers, not events, so one customer opening a recipe many times does not skew the save rate.
    @Query(value = STAFF_RECIPE + """
            , seen as (
                select i.recipe_id, i.customer_id, bool_or(i.interaction_type = 'BOOKMARK') as saved
                from recipe_interactions i
                where i.occurred_at >= :from and i.occurred_at < :to
                group by i.recipe_id, i.customer_id
                having bool_or(i.interaction_type = 'VIEW')
            )
            select r.id as recipe_id, r.title, s.viewers, s.savers,
                   coalesce((select avg(t.score) from ratings t where t.recipe_id = r.id), 0) as average_rating,
                   (select count(*) from ratings t where t.recipe_id = r.id) as rating_count
            from (
                select recipe_id, count(*) as viewers, count(*) filter (where saved) as savers
                from seen group by recipe_id
            ) s
            join staff_recipe r on r.id = s.recipe_id
            where r.status = 'PUBLISHED'
            order by s.viewers desc, r.id
            limit :limit
            """, nativeQuery = true)
    List<PerformanceRow> findPerformance(@Param("userId") UUID userId, @Param("all") boolean all,
                                         @Param("from") Instant from, @Param("to") Instant to,
                                         @Param("limit") int limit);

    @Query(value = STAFF_RECIPE + """
            select t.score, count(*) as total
            from ratings t join staff_recipe r on r.id = t.recipe_id
            where r.status = 'PUBLISHED'
            group by t.score
            """, nativeQuery = true)
    List<ScoreTotal> countRatingsByScore(@Param("userId") UUID userId, @Param("all") boolean all);

    @Query(value = STAFF_RECIPE + """
            select r.id as recipe_id, r.title, avg(t.score) as average_rating, count(*) as rating_count
            from ratings t join staff_recipe r on r.id = t.recipe_id
            where r.status = 'PUBLISHED'
            group by r.id, r.title
            having count(*) >= :minRatings and avg(t.score) < :maxScore
            order by average_rating, rating_count desc, r.id
            limit :limit
            """, nativeQuery = true)
    List<LowRatedRow> findLowRated(@Param("userId") UUID userId, @Param("all") boolean all,
                                   @Param("minRatings") int minRatings, @Param("maxScore") BigDecimal maxScore,
                                   @Param("limit") int limit);

    @Query(value = """
            select c.id as category_id, c.name, count(*) as recipes, coalesce(sum(v.views), 0) as views
            from recipe r
            join users u on u.id = r.user_id
            left join recipe_categories c on c.id = r.category_id
            left join (
                select recipe_id, count(*) as views from recipe_interactions
                where interaction_type = 'VIEW' and occurred_at >= :since
                group by recipe_id
            ) v on v.recipe_id = r.id
            where r.status = 'PUBLISHED' and u.role <> 'CUSTOMER'
            group by c.id, c.name
            order by coalesce(sum(v.views), 0) / count(*) desc, c.name
            """, nativeQuery = true)
    List<CategoryRow> findCategoryDemand(@Param("since") Instant since);

    @Query(value = "select skill_level as level, count(*) as total from customers group by skill_level",
            nativeQuery = true)
    List<LevelTotal> countCustomersBySkill();

    @Query(value = """
            select r.difficulty as level, count(*) as total
            from recipe r join users u on u.id = r.user_id
            where r.status = 'PUBLISHED' and u.role <> 'CUSTOMER'
            group by r.difficulty
            """, nativeQuery = true)
    List<LevelTotal> countRecipesByDifficulty();

    // Costs belong to whoever asked for the video; those without a video (library clips) only show in scope ALL.
    String VIDEO_COST = """
            with cost as (
                select c.*, coalesce(c.credits, 0) as amount
                from video_cost_entries c
                where (:all = true or c.user_id = :userId) and c.created_at >= :from and c.created_at < :to
            )
            """;

    String VIDEO_COST_SUMS = """
                   sum(amount) as credits,
                   coalesce(sum(amount) filter (where type = 'CLIP'), 0) as clip_credits,
                   coalesce(sum(amount) filter (where type = 'VOICE'), 0) as voice_credits,
                   coalesce(sum(amount) filter (where type = 'RENDER'), 0) as render_credits,
                   coalesce(sum(amount) filter (where render_id is null), 0) as library_credits,
                   count(*) filter (where type = 'CLIP' and render_id is not null) as new_clips,
                   count(*) filter (where type = 'REUSED_CLIP') as reused_clips,
                   count(*) filter (where credits is null) as unknown_items
            """;

    @Query(value = VIDEO_COST + "select cast(created_at at time zone 'Asia/Ho_Chi_Minh' as date) as cost_date,\n"
            + VIDEO_COST_SUMS + "from cost group by 1", nativeQuery = true)
    List<DailyVideoCost> findDailyVideoCost(@Param("userId") UUID userId, @Param("all") boolean all,
                                            @Param("from") Instant from, @Param("to") Instant to);

    /** One video's steps may be paid on two days, so the number of videos can't be summed from the days. */
    @Query(value = VIDEO_COST + "select count(distinct render_id) from cost", nativeQuery = true)
    long countVideosWithCost(@Param("userId") UUID userId, @Param("all") boolean all,
                             @Param("from") Instant from, @Param("to") Instant to);

    @Query(value = VIDEO_COST + """
            select v.*, u.full_name as created_by, r.status
            from (
                select render_id, recipe_id, user_id, max(recipe_title) as recipe_title, min(created_at) as first_cost_at,
            """ + VIDEO_COST_SUMS + """
                from cost where render_id is not null
                group by render_id, recipe_id, user_id
            ) v
            left join users u on u.id = v.user_id
            left join recipe_video_renders r on r.id = v.render_id
            order by v.credits desc, v.first_cost_at desc
            limit :limit
            """, nativeQuery = true)
    List<VideoCostRow> findVideoCosts(@Param("userId") UUID userId, @Param("all") boolean all,
                                      @Param("from") Instant from, @Param("to") Instant to,
                                      @Param("limit") int limit);

    interface VideoCostSums {
        BigDecimal getCredits();
        BigDecimal getClipCredits();
        BigDecimal getVoiceCredits();
        BigDecimal getRenderCredits();
        BigDecimal getLibraryCredits();
        long getNewClips();
        long getReusedClips();
        long getUnknownItems();
    }

    interface DailyVideoCost extends VideoCostSums {
        LocalDate getCostDate();
    }

    interface VideoCostRow extends VideoCostSums {
        UUID getRenderId();
        UUID getRecipeId();
        String getRecipeTitle();
        String getCreatedBy();
        String getStatus();
        Instant getFirstCostAt();
    }

    interface DailyEngagement {
        LocalDate getInteractionDate();
        long getViews();
        long getBookmarks();
    }

    interface PerformanceRow {
        UUID getRecipeId();
        String getTitle();
        long getViewers();
        long getSavers();
        BigDecimal getAverageRating();
        long getRatingCount();
    }

    interface ScoreTotal {
        int getScore();
        long getTotal();
    }

    interface LowRatedRow {
        UUID getRecipeId();
        String getTitle();
        BigDecimal getAverageRating();
        long getRatingCount();
    }

    interface CategoryRow {
        UUID getCategoryId();
        String getName();
        long getRecipes();
        long getViews();
    }

    interface LevelTotal {
        String getLevel();
        long getTotal();
    }

    interface TodoCounts {
        long getUnansweredComment();
        long getIngredientApproval();
        long getToolApproval();
        long getUnitApproval();
        long getVegetarianTag();
        long getVideoFailed();
        long getStaleDraft();
    }
}
