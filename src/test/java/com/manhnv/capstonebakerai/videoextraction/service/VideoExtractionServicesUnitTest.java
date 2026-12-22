package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.service.impl.RecipeVideoExtractionServiceImpl;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyType;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyCause;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeExtractionDiscrepancy;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.loyalty.exception.LoyaltyErrorCode;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeService;
import com.manhnv.capstonebakerai.testsupport.R2Objects;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.videoextraction.client.GeminiVideoClient;
import com.manhnv.capstonebakerai.videoextraction.client.R2SourceStream;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeExtractionDiscrepancyRepository;
import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeSourceStatsResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionSaveResponse;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import jakarta.persistence.EntityManager;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.core.exception.SdkException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class VideoExtractionServicesUnitTest {

    private static final long MB = 1024L * 1024;
    private final RecipeVideoExtractionProperties properties = new RecipeVideoExtractionProperties();
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final R2StorageService storage = mock(R2StorageService.class);
    private final GeminiVideoClient gemini = mock(GeminiVideoClient.class);
    private final ExtractedRecipePersister mockPersister = mock(ExtractedRecipePersister.class);
    private final RecipeService recipeService = mock(RecipeService.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final LoyaltyService loyaltyService = mock(LoyaltyService.class);
    private final RecipeExtractionDiscrepancyRepository discrepancyRepository = mock(RecipeExtractionDiscrepancyRepository.class);

    private final RecipeCategoryRepository categoryRepository = mock(RecipeCategoryRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final IngredientAliasRepository aliasRepository = mock(IngredientAliasRepository.class);
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final CatalogItemResolver catalogItemResolver = new CatalogItemResolver(ingredientRepository, toolRepository,
            unitRepository, mock(MeasurementUnitAliasRepository.class), new IngredientNormalizer());
    private final IngredientNormalizer normalizer = new IngredientNormalizer();
    private final ExtractedRecipeMatcher matcher = new ExtractedRecipeMatcher(categoryRepository, toolRepository,
            ingredientRepository, aliasRepository, normalizer, catalogItemResolver);
    private final ExtractedRecipeSanitizer sanitizer = new ExtractedRecipeSanitizer();

    private final RecipeVideoExtractionJobFixture jobs = new RecipeVideoExtractionJobFixture();
    private final RecipeRepository extractionRecipes = mock(RecipeRepository.class);
    private final RecipeVideoExtractionServiceImpl service = new RecipeVideoExtractionServiceImpl(properties, mediaRepository,
            storage, gemini, sanitizer, matcher, recipeService, customerRepository, loyaltyService,
            extractionRecipes, discrepancyRepository, jobs.repository, jobs.completer(mockPersister), jobs.dispatcher,
            jobs.sourceStatsCalculator, jobs.sourceStatsJson);

    private final UUID userId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private final UUID usageId = UUID.randomUUID();
    private final UUID recipeId = UUID.randomUUID();
    private final RecipeCategory cake = RecipeCategory.builder().id(UUID.randomUUID()).name("Bánh ngọt").build();
    private final RecipeCategory other = RecipeCategory.builder().id(UUID.randomUUID()).name("Khác").build();
    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Tool bowl = Tool.builder().id(UUID.randomUUID()).name("Tô trộn").build();
    private Media video;

    @BeforeEach
    void setUp() {
        TestAuth.login(userId, "ROLE_CUSTOMER");
        properties.setEnabled(true);
        properties.setApiKey("gemini-key");
        video = Media.builder().id(UUID.randomUUID()).type(MediaType.VIDEO).status(MediaStatus.TEMP).uploadedBy(userId)
                .url("https://cdn.example.com/media/videos/a.mp4").build();
        when(mediaRepository.findById(video.getId())).thenReturn(Optional.of(video));
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(Customer.builder().id(customerId).build()));
        when(storage.publicObjectKey(video.getUrl())).thenReturn(Optional.of("media/videos/a.mp4"));
        when(storage.contentLength(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenReturn(20 * MB);
        when(storage.openStream(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenAnswer(inv -> R2Objects.stream(new byte[]{1, 2, 3}));
        when(loyaltyService.chargeForAi(customerId, AiFeature.RECIPE_VIDEO)).thenReturn(usageId);
        when(mockPersister.save(any(), any(), any())).thenReturn(recipeId);
        when(extractionRecipes.existsById(recipeId)).thenReturn(true);
        when(recipeService.getDetail(recipeId)).thenReturn(RecipeResponse.builder().id(recipeId).recipeStatus(RecipeStatus.PERSONAL).build());
        when(categoryRepository.findAll()).thenReturn(List.of(cake));
        when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour));
        when(toolRepository.findAll()).thenReturn(List.of(bowl));
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private static RawExtractedRecipe raw(Boolean isRecipe) {
        return new RawExtractedRecipe(isRecipe, "Bánh ngọt", "Bánh bông lan", "Mềm xốp", "easy", null, null, null, null, null, null, 4,
                List.of(new RawExtractedRecipe.Tool("t1", "Tô trộn", BigDecimal.ONE, null, null, null, null, null)),
                List.of(new RawExtractedRecipe.Ingredient("i1", "Bột mì", "g", new BigDecimal("200"), null, null, null, null, null)),
                List.of(new RawExtractedRecipe.Step(1, "Trộn bột", 10, null, null, null, "PREPARATION",
                        List.of(new RawExtractedRecipe.ToolRef("t1", null, null, null)), List.of(new RawExtractedRecipe.IngredientRef("i1", new BigDecimal("200"), null, null)), null, null, null, null)), null, null, null, null, null, null, null, null);
    }

    private void geminiReturns(RawExtractedRecipe raw) {
        when(gemini.extractRecipe(any(), anyString(), anyString())).thenReturn(raw);
    }

    private void assertNotCharged() {
        verify(loyaltyService, never()).chargeForAi(any(), any());
        verify(mockPersister, never()).save(any(), any(), any());
    }

    // UTCID01
    @Test
    void extractAndSaveRecipeFromVideo_bakingVideo_shouldChargeAndSavePersonalRecipe() {
        geminiReturns(raw(true));
        var saved = RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId());
        RecipeResponse response = saved.recipe();
        assertThat(response.getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
        assertThat(saved.sourceStats()).isNotNull();
        verify(loyaltyService).chargeForAi(customerId, AiFeature.RECIPE_VIDEO);
        verify(mockPersister).save(eq(video.getId()), eq(userId), any());
        verify(loyaltyService, never()).refundAiError(any(), any());
    }

    // UTCID02
    @Test
    void extractAndSaveRecipeFromVideo_videoOfExactly250Megabytes_shouldBeAccepted() {
        when(storage.contentLength(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenReturn(250 * MB);
        geminiReturns(raw(true));
        assertThat(RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()).recipe().getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
        verify(loyaltyService).chargeForAi(customerId, AiFeature.RECIPE_VIDEO);
    }

    // UTCID03
    @Test
    void extractAndSaveRecipeFromVideo_userWithoutCustomerProfile_shouldThrowProfileNotFound() {
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
        assertNotCharged();
    }

    // UTCID04
    @Test
    void extractAndSaveRecipeFromVideo_extractionDisabled_shouldThrowNotConfigured() {
        properties.setEnabled(false);
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.EXTRACTION_NOT_CONFIGURED);
        assertNotCharged();
    }

    // UTCID05
    @Test
    void extractAndSaveRecipeFromVideo_unknownMedia_shouldThrowMediaNotFound() {
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, UUID.randomUUID()), RecipeVideoExtractionErrorCode.MEDIA_NOT_FOUND);
        assertNotCharged();
    }

    // UTCID06
    @Test
    void extractAndSaveRecipeFromVideo_imageMedia_shouldThrowMediaNotVideo() {
        video.setType(MediaType.IMAGE);
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.MEDIA_NOT_VIDEO);
        assertNotCharged();
    }

    // UTCID07
    @Test
    void extractAndSaveRecipeFromVideo_urlOutsidePublicStorage_shouldThrowVideoNotReadable() {
        when(storage.publicObjectKey(video.getUrl())).thenReturn(Optional.empty());
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        assertNotCharged();
    }

    // UTCID08
    @Test
    void extractAndSaveRecipeFromVideo_aviVideo_shouldThrowUnsupportedVideoType() {
        when(storage.publicObjectKey(video.getUrl())).thenReturn(Optional.of("media/videos/a.avi"));
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.UNSUPPORTED_VIDEO_TYPE);
        assertNotCharged();
    }

    // UTCID09
    @Test
    void extractAndSaveRecipeFromVideo_videoOver250Megabytes_shouldThrowVideoTooLarge() {
        when(storage.contentLength(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenReturn(250 * MB + 1);
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.VIDEO_TOO_LARGE);
        assertNotCharged();
    }

    // UTCID10
    @Test
    void extractAndSaveRecipeFromVideo_notEnoughPoints_shouldThrowWithoutCallingAi() {
        when(loyaltyService.chargeForAi(customerId, AiFeature.RECIPE_VIDEO)).thenThrow(new AppException(LoyaltyErrorCode.INSUFFICIENT_POINTS));
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), LoyaltyErrorCode.INSUFFICIENT_POINTS);
        verifyNoInteractions(gemini);
        verify(mockPersister, never()).save(any(), any(), any());
    }

    // UTCID11
    @Test
    void extractAndSaveRecipeFromVideo_notABakingVideo_shouldKeepChargeAndThrowNotARecipe() {
        geminiReturns(raw(false));
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.NOT_A_RECIPE);
        verify(loyaltyService).chargeForAi(customerId, AiFeature.RECIPE_VIDEO);
        verify(loyaltyService, never()).refundAiError(any(), any());
        verify(mockPersister, never()).save(any(), any(), any());
    }

    // UTCID12
    @Test
    void extractAndSaveRecipeFromVideo_aiRefused_shouldKeepChargeAndThrowAiRefused() {
        when(gemini.extractRecipe(any(), anyString(), anyString())).thenThrow(new AppException(RecipeVideoExtractionErrorCode.AI_REFUSED));
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.AI_REFUSED);
        verify(loyaltyService, never()).refundAiError(any(), any());
        verify(mockPersister, never()).save(any(), any(), any());
    }

    // UTCID13
    @Test
    void extractAndSaveRecipeFromVideo_aiTimeout_shouldRefundAndThrowAiTimeout() {
        when(gemini.extractRecipe(any(), anyString(), anyString())).thenThrow(new AppException(RecipeVideoExtractionErrorCode.AI_TIMEOUT));
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        verify(loyaltyService).refundAiError(usageId, "AI gặp lỗi");
        verify(mockPersister, never()).save(any(), any(), any());
    }

    // UTCID14
    @Test
    void extractAndSaveRecipeFromVideo_invalidAiReply_shouldRefundAndThrowInvalidResponse() {
        geminiReturns(raw(null));
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        verify(loyaltyService).refundAiError(usageId, "AI gặp lỗi");
        verify(mockPersister, never()).save(any(), any(), any());
    }

    private void assertPreviewHasNoSideEffects() {
        verifyNoInteractions(loyaltyService);
        verify(mockPersister, never()).save(any(), any(), any());
        verify(categoryRepository, never()).save(any());
    }

    // UTCID01
    @Test
    void previewRecipeFromVideo_bakingVideo_shouldReturnMatchedRecipeWithoutSideEffects() {
        geminiReturns(raw(true));
        RecipeVideoExtractionResponse response = service.preview(video.getId());
        assertThat(response.isRecipe()).isTrue();
        assertThat(response.category().matched()).isTrue();
        assertThat(response.category().categoryId()).isEqualTo(cake.getId());
        assertThat(response.ingredients().get(0).ingredientId()).isEqualTo(flour.getId());
        assertThat(response.tools().get(0).toolId()).isEqualTo(bowl.getId());
        assertThat(response.sourceStats()).isNotNull();
        assertThat(response.sourceStats().formulaVersion()).isEqualTo(1);
        assertPreviewHasNoSideEffects();
    }

    // UTCID02
    @Test
    void previewRecipeFromVideo_notABakingVideo_shouldReturnEmptyResultWithoutSideEffects() {
        geminiReturns(raw(false));
        RecipeVideoExtractionResponse response = service.preview(video.getId());
        assertThat(response.isRecipe()).isFalse();
        assertThat(response.ingredients()).isEmpty();
        assertThat(response.tools()).isEmpty();
        assertThat(response.steps()).isEmpty();
        assertThat(response.sourceStats()).isNull();
        assertPreviewHasNoSideEffects();
    }

    @Test
    void previewRecipeFromVideo_bakingVideo_shouldReturnSourceStats() {
        geminiReturns(raw(true));

        RecipeSourceStatsResponse stats = service.preview(video.getId()).sourceStats();

        assertThat(stats).isNotNull();
        assertThat(stats.formulaVersion()).isEqualTo(1);
        assertThat(stats.key()).isEqualTo("recipe");
        assertThat(stats.slots()).isPositive();
        assertThat(stats.children()).extracting(RecipeSourceStatsResponse::key)
                .containsExactly("recipeInfo", "ingredients", "tools", "steps");
        // raw(true) has no source for any value: everything known is ESTIMATED or DERIVED, nothing STATED.
        assertThat(stats.stated()).isEqualByComparingTo("0");
        assertThat(stats.stated().add(stats.estimated()).add(stats.derived()).add(stats.missing()))
                .isEqualByComparingTo("100");
        assertPreviewHasNoSideEffects();
    }

    @Test
    void extractAndSaveRecipeFromVideo_bakingVideo_shouldStoreAndReturnSourceStats() {
        geminiReturns(raw(true));

        RecipeVideoExtractionSaveResponse saved = RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId());

        assertThat(saved.sourceStats()).isNotNull();
        assertThat(saved.sourceStats().formulaVersion()).isEqualTo(1);
        // Stored with the job, and the GET job reads it back unchanged.
        RecipeVideoExtractionJob job = jobs.only();
        assertThat(job.getSourceStats()).startsWith("{\"formulaVersion\":1");
        assertThat(service.getJob(job.getId()).result().sourceStats()).isEqualTo(saved.sourceStats());
    }

    @Test
    void getJob_oldJobWithoutSourceStats_shouldReturnNullSourceStats() {
        geminiReturns(raw(true));
        RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId());
        RecipeVideoExtractionJob job = jobs.only();
        job.setSourceStats(null);

        RecipeVideoExtractionSaveResponse result = service.getJob(job.getId()).result();

        assertThat(result.recipe()).isNotNull();
        assertThat(result.sourceStats()).isNull();
    }

    // UTCID03
    @Test
    void previewRecipeFromVideo_blankApiKey_shouldThrowNotConfigured() {
        properties.setApiKey("");
        assertCode(() -> service.preview(video.getId()), RecipeVideoExtractionErrorCode.EXTRACTION_NOT_CONFIGURED);
        assertPreviewHasNoSideEffects();
    }

    // UTCID04
    @Test
    void previewRecipeFromVideo_unknownMedia_shouldThrowMediaNotFound() {
        assertCode(() -> service.preview(UUID.randomUUID()), RecipeVideoExtractionErrorCode.MEDIA_NOT_FOUND);
        assertPreviewHasNoSideEffects();
    }

    // UTCID08
    @Test
    void previewRecipeFromVideo_videoOfAnotherUser_shouldThrowMediaAccessDenied() {
        video.setUploadedBy(UUID.randomUUID());
        assertCode(() -> service.preview(video.getId()), RecipeVideoExtractionErrorCode.MEDIA_ACCESS_DENIED);
        assertPreviewHasNoSideEffects();
    }

    // UTCID15
    @Test
    void extractAndSaveRecipeFromVideo_videoOfAnotherUser_shouldThrowMediaAccessDenied() {
        video.setUploadedBy(UUID.randomUUID());
        assertCode(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, video.getId()), RecipeVideoExtractionErrorCode.MEDIA_ACCESS_DENIED);
        assertNotCharged();
    }

    // UTCID05
    @Test
    void previewRecipeFromVideo_imageMedia_shouldThrowMediaNotVideo() {
        video.setType(MediaType.IMAGE);
        assertCode(() -> service.preview(video.getId()), RecipeVideoExtractionErrorCode.MEDIA_NOT_VIDEO);
        assertPreviewHasNoSideEffects();
    }

    // UTCID06
    @Test
    void previewRecipeFromVideo_storageFails_shouldThrowVideoNotReadable() {
        when(storage.openStream(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenThrow(SdkException.builder().message("R2 down").build());
        assertCode(() -> service.preview(video.getId()), RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        verifyNoInteractions(gemini);
        assertPreviewHasNoSideEffects();
    }

    // UTCID07
    @Test
    void previewRecipeFromVideo_aiQuotaExceeded_shouldThrowQuotaExceeded() {
        when(gemini.extractRecipe(any(), anyString(), anyString())).thenThrow(new AppException(RecipeVideoExtractionErrorCode.AI_QUOTA_EXCEEDED));
        assertCode(() -> service.preview(video.getId()), RecipeVideoExtractionErrorCode.AI_QUOTA_EXCEEDED);
        assertPreviewHasNoSideEffects();
    }

    private static final class TrackedStream extends java.io.ByteArrayInputStream {
        boolean closed;

        TrackedStream(byte[] content) {
            super(content);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    void previewRecipeFromVideo_r2Stream_shouldSendContentLengthAndCloseStream() {
        TrackedStream r2 = new TrackedStream(new byte[]{1, 2, 3, 4, 5});
        when(storage.openStream(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenReturn(R2Objects.stream(r2, 5));
        org.mockito.ArgumentCaptor<R2SourceStream> sent = org.mockito.ArgumentCaptor.forClass(R2SourceStream.class);
        when(gemini.extractRecipe(sent.capture(), eq("video/mp4"), anyString())).thenReturn(raw(true));

        service.preview(video.getId());

        assertThat(sent.getValue().contentLength()).isEqualTo(5);
        assertThat(r2.closed).isTrue();
    }

    @Test
    void previewRecipeFromVideo_geminiFails_shouldCloseR2Stream() {
        TrackedStream r2 = new TrackedStream(new byte[]{1, 2, 3});
        when(storage.openStream(R2BucketType.PUBLIC, "media/videos/a.mp4")).thenReturn(R2Objects.stream(r2, 3));
        when(gemini.extractRecipe(any(), anyString(), anyString())).thenThrow(new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE));

        assertCode(() -> service.preview(video.getId()), RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        assertThat(r2.closed).isTrue();
    }

    private static RawExtractedRecipe.Step rawStep(Integer number, String instruction, Integer duration, String type,
                                                   List<RawExtractedRecipe.IngredientRef> ingredients) {
        return new RawExtractedRecipe.Step(number, instruction, duration, null, null, null, type, null, ingredients, null, null, null, null);
    }

    private static RawExtractedRecipe recipeWith(String title, String difficulty, Integer prep, Integer servings,
                                                 List<RawExtractedRecipe.Ingredient> ingredients, List<RawExtractedRecipe.Step> steps) {
        return new RawExtractedRecipe(true, " Bánh ngọt ", title, " Mô tả ", difficulty, prep, null, null, null, null, null, servings, null, ingredients, steps, null, null, null, null, null, null, null, null);
    }

    private static RawExtractedRecipe.Ingredient rawIngredient(String key, String name, String qty) {
        return new RawExtractedRecipe.Ingredient(key, name, "g", qty == null ? null : new BigDecimal(qty), null, null, null, null, null);
    }

    // UTCID01
    @Test
    void sanitizeExtractedRecipe_validRecipe_shouldTrimTextAndFillTimes() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("  Bánh flan  ", "MEDIUM", null, 4,
                List.of(rawIngredient("i1", " Trứng ", "4")),
                List.of(rawStep(1, " Đánh trứng ", 10, "PREPARATION", List.of(new RawExtractedRecipe.IngredientRef("i1", new BigDecimal("4"), null, null))))));
        assertThat(result.isBakingRecipe()).isTrue();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(result.categoryName()).isEqualTo("Bánh ngọt");
        assertThat(result.description()).isEqualTo("Mô tả");
        assertThat(result.ingredients().get(0).name()).isEqualTo("Trứng");
        assertThat(result.steps().get(0).instruction()).isEqualTo("Đánh trứng");
        assertThat(result.prepTimeMinutes()).isEqualTo(10);
    }

    // UTCID02
    @Test
    void sanitizeExtractedRecipe_unorderedAndBlankSteps_shouldDropBlankAndRenumber() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("Bánh", null, null, null, List.of(),
                List.of(rawStep(3, "Nướng", 20, "COOKING", null), rawStep(1, "Trộn", 5, "PREPARATION", null), rawStep(2, "  ", 5, "COOKING", null))));
        assertThat(result.steps()).extracting(ExtractedRecipe.Step::stepNumber).containsExactly(1, 2);
        assertThat(result.steps()).extracting(ExtractedRecipe.Step::instruction).containsExactly("Trộn", "Nướng");
    }

    // UTCID03
    @Test
    void sanitizeExtractedRecipe_duplicateIngredientKeys_shouldMakeKeysUnique() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("Bánh", null, null, null,
                List.of(rawIngredient("i1", "Bột mì", "100"), rawIngredient("i1", "Đường", "50")), List.of()));
        assertThat(result.ingredients()).extracting(ExtractedRecipe.Ingredient::key).containsExactly("i1", "i2");
    }

    // UTCID04
    @Test
    void sanitizeExtractedRecipe_titleOver255Characters_shouldCutTo255() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("T".repeat(300), null, null, null, List.of(), List.of()));
        assertThat(result.title()).hasSize(255);
    }

    // UTCID05
    @Test
    void sanitizeExtractedRecipe_moreThan100Ingredients_shouldKeep100() {
        List<RawExtractedRecipe.Ingredient> many = new ArrayList<>();
        for (int i = 1; i <= 101; i++) many.add(rawIngredient("i" + i, "NL " + i, "1"));
        assertThat(sanitizer.sanitize(recipeWith("Bánh", null, null, null, many, List.of())).ingredients()).hasSize(100);
    }

    // UTCID06
    @Test
    void sanitizeExtractedRecipe_stepsUseMoreThanTotal_shouldRaiseIngredientTotal() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("Bánh", null, null, null,
                List.of(rawIngredient("i1", "Bột mì", "100")),
                List.of(rawStep(1, "Trộn", 5, "PREPARATION", List.of(new RawExtractedRecipe.IngredientRef("i1", new BigDecimal("100"), null, null))),
                        rawStep(2, "Nhồi", 5, "PREPARATION", List.of(new RawExtractedRecipe.IngredientRef("i1", new BigDecimal("50"), null, null))))));
        assertThat(result.ingredients().get(0).quantity()).isEqualByComparingTo("150");
    }

    // UTCID07
    @Test
    void sanitizeExtractedRecipe_lowercaseOrUnknownEnums_shouldMapToKnownValues() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("Bánh", "easy", null, null, List.of(),
                List.of(rawStep(1, "Nướng", 20, "baking", null))));
        assertThat(result.difficulty()).isEqualTo(DifficultyEnum.EASY);
        assertThat(result.steps().get(0).recipeStepType()).isEqualTo(RecipeStepType.COOKING);
    }

    // UTCID08
    @Test
    void sanitizeExtractedRecipe_prepTimeWithoutSteps_shouldKeepStatedTime() {
        assertThat(sanitizer.sanitize(recipeWith("Bánh", null, 10, null, List.of(), List.of())).prepTimeMinutes()).isEqualTo(10);
    }

    // UTCID09
    @Test
    void sanitizeExtractedRecipe_stepReferencesUnknownKey_shouldDropThatReference() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("Bánh", null, null, null,
                List.of(rawIngredient("i1", "Bột mì", "100")),
                List.of(rawStep(1, "Trộn", 5, "PREPARATION", List.of(new RawExtractedRecipe.IngredientRef("x9", BigDecimal.ONE, null, null),
                        new RawExtractedRecipe.IngredientRef("i1", new BigDecimal("100"), null, null))))));
        assertThat(result.steps().get(0).ingredients()).extracting(ExtractedRecipe.ItemRef::key).containsExactly("i1");
    }

    // UTCID10
    @Test
    void sanitizeExtractedRecipe_negativeOrZeroNumbers_shouldBecomeNull() {
        ExtractedRecipe result = sanitizer.sanitize(recipeWith("Bánh", null, null, 0,
                List.of(rawIngredient("i1", "Bột mì", "-1")), List.of(rawStep(1, "Trộn", -5, "PREPARATION", null))));
        assertThat(result.ingredients().get(0).quantity()).isNull();
        assertThat(result.steps().get(0).durationMinutes()).isNull();
        assertThat(result.servings()).isNull();
    }

    // UTCID11
    @Test
    void sanitizeExtractedRecipe_null_shouldReturnNotRecipe() {
        assertThat(sanitizer.sanitize(null)).isEqualTo(ExtractedRecipe.notRecipe());
    }

    // UTCID12
    @Test
    void sanitizeExtractedRecipe_notABakingRecipe_shouldReturnNotRecipe() {
        assertThat(sanitizer.sanitize(raw(false))).isEqualTo(ExtractedRecipe.notRecipe());
    }

    private static ExtractedRecipe extracted(String category, List<ExtractedRecipe.Ingredient> ingredients, List<ExtractedRecipe.Tool> tools) {
        return new ExtractedRecipe(true, category, "Bánh", null, null, null, null, null, tools, ingredients,
                List.of(new ExtractedRecipe.Step(1, "Trộn", 5, null, RecipeStepType.PREPARATION, List.of(), List.of())),
                List.of(), SourceTally.empty());
    }

    private static ExtractedRecipe.Ingredient ing(String key, String name) {
        return new ExtractedRecipe.Ingredient(key, name, "g", new BigDecimal("100"), null);
    }

    private IngredientAlias flourAlias() {
        IngredientAlias alias = new IngredientAlias();
        alias.setId(UUID.randomUUID());
        alias.setIngredient(flour);
        alias.setAlias("flour");
        alias.setNormalizedAlias("flour");
        return alias;
    }

    // UTCID01
    @Test
    void matchExtractedRecipe_namesInDifferentCase_shouldMatchCategoryIngredientAndTool() {
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("BÁNH NGỌT", List.of(ing("i1", "Bột Mì")),
                List.of(new ExtractedRecipe.Tool("t1", "tô trộn", BigDecimal.ONE, null))), false);
        assertThat(result.category().matched()).isTrue();
        assertThat(result.category().categoryId()).isEqualTo(cake.getId());
        assertThat(result.ingredients().get(0).matched()).isTrue();
        assertThat(result.ingredients().get(0).ingredientId()).isEqualTo(flour.getId());
        assertThat(result.tools().get(0).toolId()).isEqualTo(bowl.getId());
    }

    @Test
    void matchExtractedRecipe_namesWithoutDiacritics_shouldNotMatch() {
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("banh ngot", List.of(ing("i1", "bot mi")),
                List.of(new ExtractedRecipe.Tool("t1", "to tron", BigDecimal.ONE, null))), false);
        assertThat(result.category().matched()).isFalse();
        assertThat(result.ingredients().get(0).matched()).isFalse();
        assertThat(result.tools().get(0).matched()).isFalse();
    }

    // UTCID02
    @Test
    void matchExtractedRecipe_englishAlias_shouldMatchIngredient() {
        when(aliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of(flourAlias()));
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("Bánh ngọt", List.of(ing("i1", "Flour")), List.of()), false);
        assertThat(result.ingredients().get(0).matched()).isTrue();
        assertThat(result.ingredients().get(0).matchedName()).isEqualTo("Bột mì");
    }

    // UTCID03
    @Test
    void matchExtractedRecipe_unknownCategory_shouldFallBackToOtherWithoutCreating() {
        when(categoryRepository.findAll()).thenReturn(List.of(cake, other));
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("Pizza", List.of(), List.of()), false);
        assertThat(result.category().matched()).isFalse();
        assertThat(result.category().categoryId()).isEqualTo(other.getId());
        verify(categoryRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void matchExtractedRecipe_unknownCategoryWithCreateAllowed_shouldCreateOther() {
        when(categoryRepository.save(any())).thenAnswer(inv -> {
            RecipeCategory created = inv.getArgument(0);
            created.setId(UUID.randomUUID());
            return created;
        });
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("Pizza", List.of(), List.of()), true);
        assertThat(result.category().matched()).isFalse();
        assertThat(result.category().matchedName()).isEqualTo("Khác");
        assertThat(result.category().categoryId()).isNotNull();
        verify(categoryRepository).save(any());
    }

    // UTCID05
    @Test
    void matchExtractedRecipe_unknownCategoryWithoutOther_shouldReturnNullCategory() {
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("Pizza", List.of(), List.of()), false);
        assertThat(result.category().categoryId()).isNull();
        verify(categoryRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void matchExtractedRecipe_nameAndAliasOfSameIngredient_shouldMatchBoth() {
        when(aliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of(flourAlias()));
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), extracted("Bánh ngọt",
                List.of(ing("i1", "Bột mì"), ing("i2", "flour")), List.of()), false);
        assertThat(result.ingredients().get(0).matched()).isTrue();
        assertThat(result.ingredients().get(1).matched()).isTrue();
        assertThat(result.ingredients().get(1).ingredientId()).isEqualTo(result.ingredients().get(0).ingredientId());
    }

    // UTCID07
    @Test
    void matchExtractedRecipe_notRecipe_shouldReturnEmptyLists() {
        RecipeVideoExtractionResponse result = matcher.match(video.getId(), ExtractedRecipe.notRecipe(), true);
        assertThat(result.isRecipe()).isFalse();
        assertThat(result.ingredients()).isEmpty();
        assertThat(result.tools()).isEmpty();
        assertThat(result.steps()).isEmpty();
    }

    // UTCID01
    @Test
    void getCategoryNameHints_namesWithSpacesAndDuplicates_shouldTrimDeduplicateAndSort() {
        when(categoryRepository.findAll()).thenReturn(List.of(cake, RecipeCategory.builder().name(" Bánh mì ").build(),
                RecipeCategory.builder().name("Bánh mì").build()));
        assertThat(matcher.categoryNameHints()).containsExactly("Bánh mì", "Bánh ngọt");
    }

    // UTCID02
    @Test
    void getCategoryNameHints_blankName_shouldBeSkipped() {
        when(categoryRepository.findAll()).thenReturn(List.of(cake, RecipeCategory.builder().name("  ").build()));
        assertThat(matcher.categoryNameHints()).containsExactly("Bánh ngọt");
    }

    // UTCID03
    @Test
    void getCategoryNameHints_moreThan100Categories_shouldKeep100() {
        List<RecipeCategory> many = new ArrayList<>();
        for (int i = 0; i < 101; i++) many.add(RecipeCategory.builder().name(String.format("C%03d", i)).build());
        when(categoryRepository.findAll()).thenReturn(many);
        assertThat(matcher.categoryNameHints()).hasSize(100);
    }

    // UTCID04
    @Test
    void getCategoryNameHints_noCategories_shouldReturnEmptyList() {
        when(categoryRepository.findAll()).thenReturn(List.of());
        assertThat(matcher.categoryNameHints()).isEmpty();
    }

    private final UserRepository userRepository = mock(UserRepository.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final RecipeStepRepository recipeStepRepository = mock(RecipeStepRepository.class);
    private final RecipeStepIngredientRepository stepIngredientRepository = mock(RecipeStepIngredientRepository.class);
    private final RecipeStepToolRepository stepToolRepository = mock(RecipeStepToolRepository.class);
    private final MeasurementUnit gram = MeasurementUnit.builder().id(UUID.randomUUID()).name("g").build();

    private ExtractedRecipePersister persister() {
        ExtractedRecipePersister persister = new ExtractedRecipePersister(matcher, userRepository, mediaRepository, recipeRepository,
                categoryRepository, ingredientRepository, toolRepository, recipeIngredientRepository, recipeToolRepository,
                recipeStepRepository, stepIngredientRepository, stepToolRepository, unitRepository, catalogItemResolver, normalizer,
                discrepancyRepository);
        ReflectionTestUtils.setField(persister, "entityManager", mock(EntityManager.class));
        when(unitRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(gram));
        when(unitRepository.getReferenceById(gram.getId())).thenReturn(gram);
        when(userRepository.findById(userId)).thenReturn(Optional.of(User.builder().userId(userId).build()));
        when(recipeRepository.save(any())).thenAnswer(inv -> {
            Recipe recipe = inv.getArgument(0);
            recipe.setId(recipeId);
            return recipe;
        });
        when(recipeStepRepository.save(any())).thenAnswer(inv -> {
            RecipeStep step = inv.getArgument(0);
            step.setId(UUID.randomUUID());
            return step;
        });
        when(categoryRepository.getReferenceById(any())).thenAnswer(inv -> RecipeCategory.builder().id(inv.getArgument(0)).build());
        when(ingredientRepository.getReferenceById(flour.getId())).thenReturn(flour);
        when(toolRepository.getReferenceById(bowl.getId())).thenReturn(bowl);
        return persister;
    }

    private static ExtractedRecipe persistable(String category, DifficultyEnum difficulty, String ingredientName, BigDecimal stepQty) {
        return new ExtractedRecipe(true, category, "Bánh bông lan", "Mềm", difficulty, 10, null, 4,
                List.of(new ExtractedRecipe.Tool("t1", "Tô trộn", BigDecimal.ONE, null)),
                List.of(new ExtractedRecipe.Ingredient("i1", ingredientName, "g", new BigDecimal("200"), null)),
                List.of(new ExtractedRecipe.Step(1, "Trộn", 10, null, RecipeStepType.PREPARATION,
                        List.of(new ExtractedRecipe.ItemRef("t1", null)), List.of(new ExtractedRecipe.ItemRef("i1", stepQty)))),
                List.of(), SourceTally.empty());
    }

    private Recipe savedRecipe() {
        ArgumentCaptor<Recipe> recipe = ArgumentCaptor.forClass(Recipe.class);
        verify(recipeRepository).save(recipe.capture());
        return recipe.getValue();
    }

    private List<RecipeIngredient> savedIngredients() {
        ArgumentCaptor<Iterable<RecipeIngredient>> links = ArgumentCaptor.forClass(Iterable.class);
        verify(recipeIngredientRepository).saveAll(links.capture());
        List<RecipeIngredient> result = new ArrayList<>();
        links.getValue().forEach(result::add);
        return result;
    }

    // UTCID01
    @Test
    void saveExtractedRecipe_matchedItems_shouldSavePersonalRecipeAndAttachVideo() {
        UUID id = persister().save(video.getId(), userId, persistable("Bánh ngọt", DifficultyEnum.EASY, "Bột mì", new BigDecimal("200")));
        assertThat(id).isEqualTo(recipeId);
        Recipe recipe = savedRecipe();
        assertThat(recipe.getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
        assertThat(recipe.getMedia()).isSameAs(video);
        assertThat(video.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(video.getTempSince()).isNull();
        RecipeIngredient link = savedIngredients().get(0);
        assertThat(link.getIngredient()).isSameAs(flour);
    }

    // UTCID02
    @Test
    void saveExtractedRecipe_unknownIngredient_shouldCreateAiGeneratedIngredient() {
        Ingredient matcha = Ingredient.builder().id(UUID.randomUUID()).name("Bột trà xanh")
                .status(CatalogStatus.AI_GENERATED).build();
        when(ingredientRepository.findByNormalizedName("Bột trà xanh")).thenReturn(Optional.of(matcha));
        persister().save(video.getId(), userId, persistable("Bánh ngọt", DifficultyEnum.EASY, "Bột trà xanh", new BigDecimal("200")));
        RecipeIngredient link = savedIngredients().get(0);
        verify(ingredientRepository).insertAiGeneratedIfAbsent("Bột trà xanh");
        assertThat(link.getIngredient()).isSameAs(matcha);
        assertThat(link.getUnit()).isSameAs(gram);
        assertThat(savedRecipe().getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
    }

    // UTCID03
    @Test
    void saveExtractedRecipe_noDifficulty_shouldDefaultToMedium() {
        persister().save(video.getId(), userId, persistable("Bánh ngọt", null, "Bột mì", new BigDecimal("200")));
        assertThat(savedRecipe().getDifficulty()).isEqualTo(DifficultyEnum.MEDIUM);
    }

    // UTCID04
    @Test
    void saveExtractedRecipe_stepWithoutQuantity_shouldUseWholeIngredientAmount() {
        persister().save(video.getId(), userId, persistable("Bánh ngọt", DifficultyEnum.EASY, "Bột mì", null));
        ArgumentCaptor<Iterable<RecipeStepIngredient>> links = ArgumentCaptor.forClass(Iterable.class);
        verify(stepIngredientRepository).saveAll(links.capture());
        assertThat(links.getValue().iterator().next().getQuantity()).isEqualByComparingTo("200");
    }

    @Test
    void saveExtractedRecipe_ingredientSplitAcrossSteps_shouldKeepMissingQuantity() {
        ExtractedRecipe extracted = new ExtractedRecipe(true, "Bánh ngọt", "Bánh", null, DifficultyEnum.EASY, 10, null, 4,
                List.of(),
                List.of(new ExtractedRecipe.Ingredient("i1", "Bột mì", "g", new BigDecimal("200"), null)),
                List.of(new ExtractedRecipe.Step(1, "Trộn", 5, null, RecipeStepType.PREPARATION, List.of(),
                                List.of(new ExtractedRecipe.ItemRef("i1", new BigDecimal("150")))),
                        new ExtractedRecipe.Step(2, "Nhồi", 5, null, RecipeStepType.PREPARATION, List.of(),
                                List.of(new ExtractedRecipe.ItemRef("i1", null)))),
                List.of(), SourceTally.empty());
        persister().save(video.getId(), userId, extracted);
        ArgumentCaptor<Iterable<RecipeStepIngredient>> links = ArgumentCaptor.forClass(Iterable.class);
        verify(stepIngredientRepository).saveAll(links.capture());
        List<BigDecimal> quantities = new ArrayList<>();
        links.getValue().forEach(link -> quantities.add(link.getQuantity()));
        assertThat(quantities).containsExactly(new BigDecimal("150"), null);
    }

    @Test
    void saveExtractedRecipe_withDiscrepancies_shouldLinkThemToRecipeIngredient() {
        ExtractedRecipe base = persistable("Bánh ngọt", DifficultyEnum.EASY, "Bột mì", new BigDecimal("200"));
        ExtractedRecipe extracted = new ExtractedRecipe(true, base.categoryName(), base.title(), base.description(),
                base.difficulty(), base.prepTimeMinutes(), base.cookTimeMinutes(), base.servings(), base.tools(),
                base.ingredients(), base.steps(),
                List.of(new ExtractedRecipe.Discrepancy(ExtractionDiscrepancyType.INGREDIENT_QUANTITY,
                                ExtractionDiscrepancyCause.VIDEO_INCONSISTENT, "i1", new BigDecimal("150"),
                                new BigDecimal("200"), "Tổng: 00:30 - 150g", "Bột mì lệch"),
                        new ExtractedRecipe.Discrepancy(ExtractionDiscrepancyType.PREP_TIME,
                                ExtractionDiscrepancyCause.AI_ESTIMATE, null, new BigDecimal("5"),
                                new BigDecimal("10"), null, "Thời gian lệch")), SourceTally.empty());
        persister().save(video.getId(), userId, extracted);

        ArgumentCaptor<Iterable<RecipeExtractionDiscrepancy>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(discrepancyRepository).saveAll(captor.capture());
        List<RecipeExtractionDiscrepancy> saved = new ArrayList<>();
        captor.getValue().forEach(saved::add);
        RecipeIngredient flourLink = savedIngredients().get(0);
        assertThat(saved).hasSize(2);
        assertThat(saved.get(0).getRecipe().getId()).isEqualTo(recipeId);
        assertThat(saved.get(0).getRecipeIngredient()).isSameAs(flourLink);
        assertThat(saved.get(0).getType()).isEqualTo(ExtractionDiscrepancyType.INGREDIENT_QUANTITY);
        assertThat(saved.get(0).getCause()).isEqualTo(ExtractionDiscrepancyCause.VIDEO_INCONSISTENT);
        assertThat(saved.get(0).getEvidence()).isEqualTo("Tổng: 00:30 - 150g");
        assertThat(saved.get(1).getRecipeIngredient()).isNull();
        assertThat(saved.get(1).getMessage()).isEqualTo("Thời gian lệch");
    }

    @Test
    void getDiscrepancies_owner_shouldReturnSavedRowsAndDenyOthers() {
        Recipe recipe = Recipe.builder().id(recipeId).user(User.builder().userId(userId).build()).build();
        RecipeRepository recipes = mock(RecipeRepository.class);
        when(recipes.findById(recipeId)).thenReturn(Optional.of(recipe));
        RecipeIngredient link = RecipeIngredient.builder().id(UUID.randomUUID()).build();
        when(discrepancyRepository.findByRecipe_IdOrderByCreatedAtAscIdAsc(recipeId)).thenReturn(List.of(
                RecipeExtractionDiscrepancy.builder().id(UUID.randomUUID()).recipe(recipe).recipeIngredient(link)
                        .type(ExtractionDiscrepancyType.INGREDIENT_QUANTITY).targetKey("i1").message("lệch").build()));
        RecipeVideoExtractionServiceImpl owned = new RecipeVideoExtractionServiceImpl(properties, mediaRepository,
                storage, gemini, sanitizer, matcher, recipeService, customerRepository,
                loyaltyService, recipes, discrepancyRepository, jobs.repository, jobs.completer(mockPersister), jobs.dispatcher,
            jobs.sourceStatsCalculator, jobs.sourceStatsJson);

        assertThat(owned.discrepancies(recipeId)).singleElement().satisfies(d -> {
            assertThat(d.recipeIngredientId()).isEqualTo(link.getId());
            assertThat(d.targetKey()).isEqualTo("i1");
        });

        recipe.setUser(User.builder().userId(UUID.randomUUID()).build());
        assertCode(() -> owned.discrepancies(recipeId), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertCode(() -> owned.discrepancies(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_FOUND);
    }

    // UTCID05
    @Test
    void saveExtractedRecipe_videoAlreadyAttached_shouldSaveWithoutVideo() {
        video.setStatus(MediaStatus.ATTACHED);
        persister().save(video.getId(), userId, persistable("Bánh ngọt", DifficultyEnum.EASY, "Bột mì", new BigDecimal("200")));
        assertThat(savedRecipe().getMedia()).isNull();
    }

    // UTCID06
    @Test
    void saveExtractedRecipe_unknownCategory_shouldCreateOtherCategory() {
        when(categoryRepository.save(any())).thenAnswer(inv -> {
            RecipeCategory created = inv.getArgument(0);
            created.setId(UUID.randomUUID());
            return created;
        });
        persister().save(video.getId(), userId, persistable("Pizza", DifficultyEnum.EASY, "Bột mì", new BigDecimal("200")));
        ArgumentCaptor<RecipeCategory> created = ArgumentCaptor.forClass(RecipeCategory.class);
        verify(categoryRepository).save(created.capture());
        assertThat(created.getValue().getName()).isEqualTo("Khác");
        assertThat(savedRecipe().getRecipeCategory().getId()).isEqualTo(created.getValue().getId());
        assertThat(video.getStatus()).isEqualTo(MediaStatus.ATTACHED);
    }

    // UTCID07
    @Test
    void saveExtractedRecipe_unknownUser_shouldThrowUnauthenticated() {
        ExtractedRecipePersister persister = persister();
        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        assertCode(() -> persister.save(video.getId(), userId, persistable("Bánh ngọt", DifficultyEnum.EASY, "Bột mì", null)),
                CommonErrorCode.UNAUTHENTICATED);
        verify(recipeRepository, never()).save(any());
        verify(recipeIngredientRepository, never()).saveAll(anyList());
    }
}
