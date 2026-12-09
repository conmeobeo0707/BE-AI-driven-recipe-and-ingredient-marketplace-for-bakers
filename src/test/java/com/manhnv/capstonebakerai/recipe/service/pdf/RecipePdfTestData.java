package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepTool;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.user.entity.User;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class RecipePdfTestData {

    static final UUID OWNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private RecipePdfTestData() {
    }

    static Recipe recipe(RecipeStatus status) {
        User owner = new User();
        owner.setUserId(OWNER_ID);
        owner.setFullName("Nguyễn Thị Bếp");

        RecipeCategory category = new RecipeCategory();
        category.setName("Bánh bông lan");

        Recipe recipe = new Recipe();
        recipe.setId(UUID.randomUUID());
        recipe.setUser(owner);
        recipe.setRecipeCategory(category);
        recipe.setTitle("Bánh bông lan trứng muối");
        recipe.setDescription("Cốt bánh mềm ẩm, sốt bơ trứng béo ngậy.");
        recipe.setDifficulty(DifficultyEnum.MEDIUM);
        recipe.setPrepTimeMinutes(30);
        recipe.setCookTimeMinutes(45);
        recipe.setServings(8);
        recipe.setAverageRating(new BigDecimal("4.50"));
        recipe.setRatingCount(10L);
        recipe.setRecipeStatus(status);

        RecipeIngredient flour = recipeIngredient(recipe, "Bột mì số 8", "250", "g", "Rây trước");
        RecipeIngredient egg = recipeIngredient(recipe, "Trứng gà", "4", "quả", null);
        recipe.setIngredients(new ArrayList<>(List.of(flour, egg)));

        RecipeTool whisk = new RecipeTool();
        whisk.setRecipe(recipe);
        whisk.setTool(tool("Phới lồng"));
        whisk.setQuantity(BigDecimal.ONE);
        recipe.setTools(new ArrayList<>(List.of(whisk)));

        RecipeStep bake = step(recipe, 2, RecipeStepType.COOKING, "Nướng 150°C trong 45 phút.", 45);
        bake.setNotes("Đặt khay nước bên dưới để mặt bánh không nứt.");
        bake.setImages(new ArrayList<>(List.of(
                stepImage(bake, 2, image("https://cdn.test/step-2b.jpg", MediaType.IMAGE, MediaStatus.ATTACHED)),
                stepImage(bake, 1, image("https://cdn.test/step-2a.jpg", MediaType.IMAGE, MediaStatus.ATTACHED)),
                stepImage(bake, 3, image("https://cdn.test/step-2c.jpg", MediaType.IMAGE, MediaStatus.DELETING)))));

        RecipeStep mix = step(recipe, 1, RecipeStepType.PREPARATION, "Đánh trứng với đường đến khi bông.", 30);
        RecipeStepIngredient mixFlour = new RecipeStepIngredient();
        mixFlour.setRecipeStep(mix);
        mixFlour.setRecipeIngredient(flour);
        mixFlour.setQuantity(new BigDecimal("250.00"));
        RecipeStepTool mixWhisk = new RecipeStepTool();
        mixWhisk.setRecipeStep(mix);
        mixWhisk.setRecipeTool(whisk);
        mix.setIngredients(new ArrayList<>(List.of(mixFlour)));
        mix.setTools(new ArrayList<>(List.of(mixWhisk)));
        recipe.setSteps(new ArrayList<>(List.of(bake, mix)));

        recipe.setMedia(image("https://cdn.test/video.mp4", MediaType.VIDEO, MediaStatus.ATTACHED));
        recipe.setImages(new ArrayList<>(List.of(
                recipeImage(recipe, 1, image("https://cdn.test/cover.jpg", MediaType.IMAGE, MediaStatus.ATTACHED)),
                recipeImage(recipe, 0, image("https://cdn.test/video-thumb.mp4", MediaType.VIDEO, MediaStatus.ATTACHED)))));
        return recipe;
    }

    static RecipeStep step(Recipe recipe, int number, RecipeStepType type, String instruction, Integer minutes) {
        RecipeStep step = new RecipeStep();
        step.setRecipe(recipe);
        step.setStepNumber(number);
        step.setRecipeStepType(type);
        step.setInstruction(instruction);
        step.setDurationMinutes(minutes);
        step.setImages(new ArrayList<>());
        step.setIngredients(new ArrayList<>());
        step.setTools(new ArrayList<>());
        return step;
    }

    static RecipeStepImage stepImage(RecipeStep step, int sortOrder, Media media) {
        RecipeStepImage image = new RecipeStepImage();
        image.setRecipeStep(step);
        image.setSortOrder(sortOrder);
        image.setMedia(media);
        return image;
    }

    static Media image(String url, MediaType type, MediaStatus status) {
        Media media = new Media();
        media.setId(UUID.randomUUID());
        media.setUrl(url);
        media.setType(type);
        media.setStatus(status);
        return media;
    }

    private static RecipeImage recipeImage(Recipe recipe, int sortOrder, Media media) {
        RecipeImage image = new RecipeImage();
        image.setRecipe(recipe);
        image.setSortOrder(sortOrder);
        image.setMedia(media);
        return image;
    }

    private static RecipeIngredient recipeIngredient(Recipe recipe, String name, String quantity, String unitName, String note) {
        Ingredient ingredient = new Ingredient();
        ingredient.setName(name);
        MeasurementUnit unit = new MeasurementUnit();
        unit.setName(unitName);
        RecipeIngredient item = new RecipeIngredient();
        item.setRecipe(recipe);
        item.setIngredient(ingredient);
        item.setQuantity(new BigDecimal(quantity));
        item.setUnit(unit);
        item.setNote(note);
        return item;
    }

    private static Tool tool(String name) {
        Tool tool = new Tool();
        tool.setName(name);
        return tool;
    }
}
