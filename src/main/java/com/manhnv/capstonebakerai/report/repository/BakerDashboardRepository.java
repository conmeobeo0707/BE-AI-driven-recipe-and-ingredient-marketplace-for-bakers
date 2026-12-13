package com.manhnv.capstonebakerai.report.repository;

import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.UUID;

public interface BakerDashboardRepository extends Repository<Recipe, UUID> {

    // staff_recipe leaves out the PERSONAL recipes customers extract from videos.
    // The catalog counts (ingredients, tools, units) are shared work and ignore the scope.
    @Query(value = """
            with staff_recipe as (
                select r.id, r.status, r.created_at
                from recipe r join users u on u.id = r.user_id
                where u.role <> 'CUSTOMER' and (:all = true or r.user_id = :userId)
            )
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
