package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecipePdfDataLoaderTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void toModel_fullRecipe_shouldIncludeEverySection() {
        RecipePdfModel model = RecipePdfDataLoader.toModel(RecipePdfTestData.recipe(RecipeStatus.PUBLISHED));

        assertEquals("Bánh bông lan trứng muối", model.title());
        assertEquals("Bánh bông lan", model.category());
        assertEquals("Nguyễn Thị Bếp", model.author());
        assertEquals("https://cdn.test/cover.jpg", model.coverImage());
        assertEquals(List.of(
                new RecipePdfFact("Chuẩn bị", "30 phút"),
                new RecipePdfFact("Nấu / nướng", "45 phút"),
                new RecipePdfFact("Tổng thời gian", "1 giờ 15 phút"),
                new RecipePdfFact("Khẩu phần", "8 người"),
                new RecipePdfFact("Độ khó", "Trung bình"),
                new RecipePdfFact("Đánh giá", "4,5/5 (10 đánh giá)")), model.facts());
        assertEquals(List.of(
                new RecipePdfItem("Bột mì số 8", "250 g", "Rây trước"),
                new RecipePdfItem("Trứng gà", "4 quả", null)), model.ingredients());
        assertEquals(List.of(new RecipePdfItem("Phới lồng", "1", null)), model.tools());
    }

    @Test
    void toModel_steps_shouldListInOneSequenceWithDetails() {
        RecipePdfModel model = RecipePdfDataLoader.toModel(RecipePdfTestData.recipe(RecipeStatus.PUBLISHED));

        assertEquals(List.of(1, 2), model.steps().stream().map(RecipePdfStep::number).toList());
        RecipePdfStep mix = model.steps().get(0);
        assertEquals(1, mix.number());
        assertEquals("Bột mì số 8 (250 g)", mix.ingredients());
        assertEquals("Phới lồng", mix.tools());

        RecipePdfStep bake = model.steps().get(1);
        assertEquals("45 phút", bake.duration());
        assertEquals("Đặt khay nước bên dưới để mặt bánh không nứt.", bake.notes());
        assertEquals(List.of("https://cdn.test/step-2a.jpg", "https://cdn.test/step-2b.jpg"), bake.images());
        assertNull(bake.ingredients());
    }

    @Test
    void toModel_mixedStepTypes_shouldOrderByStepNumber() {
        Recipe recipe = RecipePdfTestData.recipe(RecipeStatus.PUBLISHED);
        recipe.setSteps(new ArrayList<>(List.of(
                RecipePdfTestData.step(recipe, 3, RecipeStepType.PREPARATION, "Bước 3", null),
                RecipePdfTestData.step(recipe, 1, RecipeStepType.COOKING, "Bước 1", null),
                RecipePdfTestData.step(recipe, 2, RecipeStepType.PREPARATION, "Bước 2", null))));

        RecipePdfModel model = RecipePdfDataLoader.toModel(recipe);

        assertEquals(List.of(1, 2, 3), model.steps().stream().map(RecipePdfStep::number).toList());
    }

    @Test
    void toModel_manyStepImages_shouldLimitPerStepAndPerRecipe() {
        Recipe recipe = RecipePdfTestData.recipe(RecipeStatus.PUBLISHED);
        List<RecipeStep> steps = new ArrayList<>();
        for (int number = 1; number <= 12; number++) {
            RecipeStep step = RecipePdfTestData.step(recipe, number, RecipeStepType.COOKING, "Bước " + number, null);
            for (int i = 0; i < 5; i++) {
                step.getImages().add(RecipePdfTestData.stepImage(step, i, RecipePdfTestData.image(
                        "https://cdn.test/" + number + "-" + i + ".jpg", MediaType.IMAGE, MediaStatus.ATTACHED)));
            }
            steps.add(step);
        }
        recipe.setSteps(steps);

        RecipePdfModel model = RecipePdfDataLoader.toModel(recipe);

        List<RecipePdfStep> pdfSteps = model.steps();
        assertEquals(RecipePdfDataLoader.MAX_IMAGES_PER_STEP, pdfSteps.getFirst().images().size());
        assertEquals(RecipePdfDataLoader.MAX_STEP_IMAGES, model.stepImageUrls().size());
        assertEquals(0, pdfSteps.getLast().images().size());
    }

    @Test
    void ensureCanExport_publishedRecipe_shouldAllowAnyone() {
        authenticate(UUID.randomUUID(), "ROLE_CUSTOMER");
        assertDoesNotThrow(() -> RecipePdfDataLoader.ensureCanExport(RecipePdfTestData.recipe(RecipeStatus.PUBLISHED)));
    }

    @Test
    void ensureCanExport_personalRecipe_shouldAllowOnlyOwner() {
        Recipe recipe = RecipePdfTestData.recipe(RecipeStatus.PERSONAL);

        authenticate(RecipePdfTestData.OWNER_ID, "ROLE_CUSTOMER");
        assertDoesNotThrow(() -> RecipePdfDataLoader.ensureCanExport(recipe));

        authenticate(UUID.randomUUID(), "ROLE_ADMIN");
        assertNotFound(recipe);
    }

    @Test
    void ensureCanExport_draftOrHiddenRecipe_shouldAllowOnlyRecipeManagers() {
        for (RecipeStatus status : List.of(RecipeStatus.DRAFT, RecipeStatus.HIDDEN)) {
            Recipe recipe = RecipePdfTestData.recipe(status);

            authenticate(UUID.randomUUID(), "ROLE_CUSTOMER");
            assertNotFound(recipe);

            for (String role : List.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_BAKER_STAFF")) {
                authenticate(UUID.randomUUID(), role);
                assertDoesNotThrow(() -> RecipePdfDataLoader.ensureCanExport(recipe));
            }
        }
    }

    private static void assertNotFound(Recipe recipe) {
        AppException error = assertThrows(AppException.class, () -> RecipePdfDataLoader.ensureCanExport(recipe));
        assertEquals(RecipeErrorCode.RECIPE_NOT_FOUND, error.getErrorCode());
    }

    private static void authenticate(UUID userId, String role) {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject(userId.toString()).build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority(role))));
    }
}
