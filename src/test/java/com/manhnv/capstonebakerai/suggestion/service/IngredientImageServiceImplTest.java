package com.manhnv.capstonebakerai.suggestion.service;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.customer.enums.DietPreference;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenWarningHelper;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.loyalty.exception.LoyaltyErrorCode;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.loyalty.service.PaidAiRunner;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientCandidate;
import com.manhnv.capstonebakerai.catalog.service.IngredientLookupService;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.IngredientResolver;
import com.manhnv.capstonebakerai.suggestion.client.GroqIngredientVisionClient;
import com.manhnv.capstonebakerai.suggestion.client.GroqIngredientVisionClient.DetectedIngredient;
import com.manhnv.capstonebakerai.suggestion.config.IngredientVisionProperties;
import com.manhnv.capstonebakerai.suggestion.dto.IngredientImageRecognitionResponse;
import com.manhnv.capstonebakerai.suggestion.dto.IngredientImageRecognitionResponse.Item;
import com.manhnv.capstonebakerai.suggestion.exception.IngredientImageErrorCode;
import com.manhnv.capstonebakerai.suggestion.helper.IngredientImagePreprocessor;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for IngredientImageServiceImpl.recognize (paid photo recognition with a daily quota).
 * The vision client and image preprocessor are mocked; PaidAiRunner, the daily quota and the normalizer are real.
 * UTCID numbers match sheet "RecognizeIngredientImage" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class IngredientImageServiceImplTest {

    private static final String DATA_URL = "data:image/jpeg;base64,AAAA";
    private static final int PRICE = 2;
    private static final int BALANCE_AFTER_CHARGE = 8;

    @Mock CustomerRepository customerRepository;
    @Mock IngredientImagePreprocessor imagePreprocessor;
    @Mock GroqIngredientVisionClient visionClient;
    @Mock IngredientResolver ingredientResolver;
    @Mock IngredientLookupService lookupService;
    @Mock LoyaltyService loyaltyService;
    @Mock AllergenWarningHelper allergenWarningHelper;
    @Mock CatalogItemResolver catalogItemResolver;

    private final IngredientVisionProperties properties = new IngredientVisionProperties();
    private IngredientImageServiceImpl imageService;

    private final UUID userId = UUID.randomUUID();
    private final UUID usageId = UUID.randomUUID();
    private final MultipartFile photo = new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1, 2, 3});
    private Customer customer;
    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Ingredient butter = Ingredient.builder().id(UUID.randomUUID()).name("Bơ").build();
    private final Ingredient sugar = Ingredient.builder().id(UUID.randomUUID()).name("Đường").build();
    private final Ingredient egg = Ingredient.builder().id(UUID.randomUUID()).name("Trứng gà").build();
    private final MeasurementUnit eggUnit = MeasurementUnit.builder().id(UUID.randomUUID()).name("quả").build();

    @BeforeEach
    void setUp() {
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        properties.setModel("vision-model");
        properties.setDailyLimit(5);
        imageService = new IngredientImageServiceImpl(customerRepository, properties, imagePreprocessor, visionClient,
                new IngredientNormalizer(), ingredientResolver, lookupService, loyaltyService,
                new PaidAiRunner(loyaltyService), allergenWarningHelper, catalogItemResolver);

        customer = new Customer();
        customer.setId(UUID.randomUUID());

        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject(userId.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ---------- helpers ----------

    private void givenCustomer() {
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(customer));
    }

    private void givenValidImage() {
        when(imagePreprocessor.toDataUrl(photo)).thenReturn(DATA_URL);
    }

    private void givenPointsCharged() {
        when(loyaltyService.chargeForAi(customer.getId(), AiFeature.INGREDIENT_IMAGE)).thenReturn(usageId);
    }

    private void givenPriceAndBalance() {
        when(loyaltyService.priceOf(AiFeature.INGREDIENT_IMAGE)).thenReturn(PRICE);
        when(loyaltyService.getBalance(customer.getId())).thenReturn(BALANCE_AFTER_CHARGE);
    }

    /** Customer, valid image, points charged and price/balance available: everything a successful call needs. */
    private void givenReadyToRecognize() {
        givenCustomer();
        givenValidImage();
        givenPointsCharged();
        givenPriceAndBalance();
    }

    private void givenDetected(DetectedIngredient... detected) {
        when(visionClient.recognize(DATA_URL)).thenReturn(List.of(detected));
    }

    private void givenResolved(String name, Ingredient ingredient) {
        when(ingredientResolver.resolveExact(name)).thenReturn(Optional.of(ingredient));
    }

    private static DetectedIngredient detected(String name, String nameVi, boolean uncertain) {
        return new DetectedIngredient(name, nameVi, uncertain);
    }

    private static DetectedIngredient detected(String name, String nameVi, String quantity, String unit) {
        return new DetectedIngredient(name, nameVi, false, new BigDecimal(quantity), unit);
    }

    /** The catalog's unit index for this test; resolveUnit is stubbed per unit word. */
    private Map<String, MeasurementUnit> givenUnitIndex() {
        Map<String, MeasurementUnit> index = Map.of("qua", eggUnit);
        when(catalogItemResolver.unitIndex(true)).thenReturn(index);
        return index;
    }

    private static IngredientCandidate candidate(Ingredient ingredient) {
        return new IngredientCandidate(ingredient.getId(), ingredient.getName(), ingredient.getName(), 0.8,
                IngredientCandidate.MatchType.FUZZY);
    }

    private static void assertAppException(ThrowingCallable call, ErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    /** Runs successful recognitions (detecting nothing) to use up part of today's quota. */
    private IngredientImageRecognitionResponse recognizeNothing() {
        return imageService.recognize(photo);
    }

    // UTCID01
    @Test
    void recognize_twoKnownIngredients_shouldReturnMatchedItemsQuotaAndPoints() {
        givenReadyToRecognize();
        givenDetected(detected("Flour", "Bột mì", false), detected("Butter", "Bơ", true));
        givenResolved("Flour", flour);
        givenResolved("Butter", butter);

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.remainingDailyQuota()).isEqualTo(4);
        assertThat(response.pointsCharged()).isEqualTo(PRICE);
        assertThat(response.pointsBalance()).isEqualTo(BALANCE_AFTER_CHARGE);
        assertThat(response.ingredients()).extracting(Item::ingredientId).containsExactly(flour.getId(), butter.getId());
        assertThat(response.ingredients()).allSatisfy(item -> assertThat(item.matched()).isTrue());
        assertThat(response.ingredients().get(1).uncertain()).isTrue();
        verify(loyaltyService).chargeForAi(customer.getId(), AiFeature.INGREDIENT_IMAGE);
        verify(loyaltyService, never()).refundAiError(any(), anyString());
    }

    // UTCID02
    @Test
    void recognize_unknownIngredient_shouldReturnUnmatchedItemWithVietnameseCandidates() {
        givenReadyToRecognize();
        givenDetected(detected("Vanilla extract", "Chiết xuất vani", false));
        when(ingredientResolver.resolveExact(anyString())).thenReturn(Optional.empty());
        Ingredient vanilla = Ingredient.builder().id(UUID.randomUUID()).name("Vani").build();
        when(lookupService.searchAll(List.of("Vanilla extract", "Chiết xuất vani"), 3))
                .thenReturn(Map.of("Vanilla extract", List.of(), "Chiết xuất vani", List.of(candidate(vanilla))));

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.ingredients()).singleElement().satisfies(item -> {
            assertThat(item.matched()).isFalse();
            assertThat(item.ingredientId()).isNull();
            assertThat(item.observedName()).isEqualTo("Vanilla extract");
            assertThat(item.candidates()).extracting(IngredientCandidate::ingredientId).containsExactly(vanilla.getId());
        });
    }

    // UTCID03
    @Test
    void recognize_unknownIngredientWithEnglishCandidates_shouldUseEnglishCandidates() {
        givenReadyToRecognize();
        givenDetected(detected("Cocoa powder", "Bột ca cao", false));
        when(ingredientResolver.resolveExact(anyString())).thenReturn(Optional.empty());
        Ingredient cocoa = Ingredient.builder().id(UUID.randomUUID()).name("Ca cao").build();
        Ingredient chocolate = Ingredient.builder().id(UUID.randomUUID()).name("Sô cô la").build();
        when(lookupService.searchAll(List.of("Cocoa powder", "Bột ca cao"), 3))
                .thenReturn(Map.of("Cocoa powder", List.of(candidate(cocoa)), "Bột ca cao", List.of(candidate(chocolate))));

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.ingredients()).singleElement().satisfies(item ->
                assertThat(item.candidates()).extracting(IngredientCandidate::ingredientId).containsExactly(cocoa.getId()));
    }

    // UTCID04
    @Test
    void recognize_englishNameUnknownButVietnameseNameKnown_shouldMatchByVietnameseName() {
        givenReadyToRecognize();
        givenDetected(detected("All purpose flour", "Bột mì", false));
        when(ingredientResolver.resolveExact("All purpose flour")).thenReturn(Optional.empty());
        givenResolved("Bột mì", flour);

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.ingredients()).singleElement().satisfies(item -> {
            assertThat(item.matched()).isTrue();
            assertThat(item.ingredientId()).isEqualTo(flour.getId());
        });
        verify(lookupService).searchAll(List.of(), 3);
    }

    // UTCID05
    @Test
    void recognize_sameNameTwiceOrTwoNamesForOneIngredient_shouldMergeIntoOneRowKeepingUncertainFlag() {
        givenReadyToRecognize();
        givenDetected(detected("Sugar", "", false), detected("SUGAR", "Đường", true),
                detected("Flour", "Bột mì", false), detected("Wheat flour", "Bột lúa mì", true));
        givenResolved("Sugar", sugar);
        givenResolved("Flour", flour);
        givenResolved("Wheat flour", flour);

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.ingredients()).extracting(Item::ingredientId).containsExactly(sugar.getId(), flour.getId());
        Item sugarRow = response.ingredients().get(0);
        assertThat(sugarRow.vietnameseName()).isEqualTo("Đường");
        assertThat(sugarRow.uncertain()).isTrue();
        Item flourRow = response.ingredients().get(1);
        assertThat(flourRow.observedName()).isEqualTo("Flour");
        assertThat(flourRow.uncertain()).isTrue();
        // "SUGAR" is the same name as "Sugar", so it is looked up only once.
        verify(ingredientResolver, times(1)).resolveExact("Sugar");
        verify(ingredientResolver, never()).resolveExact("SUGAR");
    }

    // UTCID06
    @Test
    void recognize_knownUnknownAndSymbolOnlyNames_shouldListMatchedFirstAndSearchOnlyUnknownNames() {
        givenReadyToRecognize();
        givenDetected(detected("!!!", "", false), detected("Mystery spice", "", true), detected("Flour", "Bột mì", false));
        when(ingredientResolver.resolveExact("Mystery spice")).thenReturn(Optional.empty());
        when(ingredientResolver.resolveExact("")).thenReturn(Optional.empty());
        givenResolved("Flour", flour);
        when(lookupService.searchAll(List.of("Mystery spice"), 3)).thenReturn(Map.of("Mystery spice", List.of()));

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        // "!!!" has no letters or digits and is skipped.
        assertThat(response.ingredients()).extracting(Item::observedName).containsExactly("Flour", "Mystery spice");
        assertThat(response.ingredients()).extracting(Item::matched).containsExactly(true, false);
        assertThat(response.ingredients().get(1).candidates()).isEmpty();
        verify(lookupService).searchAll(List.of("Mystery spice"), 3);
    }

    // UTCID07
    @Test
    void recognize_fifthRecognitionOfTheDay_shouldBeAllowedWithZeroRemaining() {
        givenReadyToRecognize();
        when(visionClient.recognize(DATA_URL)).thenReturn(List.of());
        for (int call = 1; call <= 4; call++) {
            recognizeNothing();
        }

        IngredientImageRecognitionResponse fifth = imageService.recognize(photo);

        assertThat(fifth.remainingDailyQuota()).isZero();
    }

    // UTCID08
    @Test
    void recognize_sixthRecognitionOfTheDay_shouldThrowRateLimitWithoutCharging() {
        givenReadyToRecognize();
        when(visionClient.recognize(DATA_URL)).thenReturn(List.of());
        for (int call = 1; call <= 5; call++) {
            recognizeNothing();
        }
        clearInvocations(loyaltyService, visionClient);

        assertAppException(() -> imageService.recognize(photo), IngredientImageErrorCode.IMAGE_RATE_LIMIT_EXCEEDED);
        verify(loyaltyService, never()).chargeForAi(any(), any());
        verifyNoInteractions(visionClient);
    }

    // UTCID09
    @Test
    void recognize_visionFailsOrTimesOut_shouldRefundPointsAndRestoreQuota() {
        givenReadyToRecognize();
        when(visionClient.recognize(DATA_URL))
                .thenThrow(new AppException(IngredientImageErrorCode.VISION_UNAVAILABLE))
                .thenThrow(new AppException(IngredientImageErrorCode.VISION_TIMEOUT))
                .thenReturn(List.of());

        assertAppException(() -> imageService.recognize(photo), IngredientImageErrorCode.VISION_UNAVAILABLE);
        assertAppException(() -> imageService.recognize(photo), IngredientImageErrorCode.VISION_TIMEOUT);
        verify(loyaltyService, times(2)).refundAiError(usageId, "AI gặp lỗi");

        // Both failed calls gave their quota back: the next call is the first of the day.
        assertThat(recognizeNothing().remainingDailyQuota()).isEqualTo(4);
    }

    // UTCID10
    @Test
    void recognize_visionRefusesImage_shouldKeepPointsAndUseQuota() {
        givenReadyToRecognize();
        when(visionClient.recognize(DATA_URL))
                .thenThrow(new AppException(IngredientImageErrorCode.VISION_REFUSED))
                .thenReturn(List.of());

        assertAppException(() -> imageService.recognize(photo), IngredientImageErrorCode.VISION_REFUSED);
        verify(loyaltyService, never()).refundAiError(any(), anyString());

        assertThat(recognizeNothing().remainingDailyQuota()).isEqualTo(3);
    }

    // UTCID11
    @Test
    void recognize_notEnoughPoints_shouldNotCallVisionAndRestoreQuota() {
        givenCustomer();
        givenValidImage();
        when(loyaltyService.chargeForAi(customer.getId(), AiFeature.INGREDIENT_IMAGE))
                .thenThrow(new AppException(LoyaltyErrorCode.INSUFFICIENT_POINTS))
                .thenReturn(usageId);
        givenPriceAndBalance();
        when(visionClient.recognize(DATA_URL)).thenReturn(List.of());

        assertAppException(() -> imageService.recognize(photo), LoyaltyErrorCode.INSUFFICIENT_POINTS);
        verify(visionClient, never()).recognize(anyString());

        assertThat(recognizeNothing().remainingDailyQuota()).isEqualTo(4);
    }

    // UTCID12
    @Test
    void recognize_invalidImage_shouldNotChargeOrUseQuota() {
        givenCustomer();
        when(imagePreprocessor.toDataUrl(photo))
                .thenThrow(new AppException(IngredientImageErrorCode.INVALID_IMAGE))
                .thenReturn(DATA_URL);
        givenPointsCharged();
        givenPriceAndBalance();
        when(visionClient.recognize(DATA_URL)).thenReturn(List.of());

        assertAppException(() -> imageService.recognize(photo), IngredientImageErrorCode.INVALID_IMAGE);
        verify(loyaltyService, never()).chargeForAi(any(), any());

        assertThat(recognizeNothing().remainingDailyQuota()).isEqualTo(4);
    }

    // UTCID13
    @Test
    void recognize_userWithoutCustomerProfile_shouldThrowProfileNotFound() {
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        assertAppException(() -> imageService.recognize(photo), CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
        verifyNoInteractions(imagePreprocessor, loyaltyService, visionClient);
    }

    // UTCID14
    @Test
    void recognize_visionDisabledOrBlankKeyOrBlankModel_shouldThrowNotConfigured() {
        givenCustomer();
        List<Runnable> misconfigurations = List.of(
                () -> properties.setEnabled(false),
                () -> properties.setApiKey("   "),
                () -> properties.setModel("   "));

        for (Runnable misconfigure : misconfigurations) {
            properties.setEnabled(true);
            properties.setApiKey("test-key");
            properties.setModel("vision-model");
            misconfigure.run();

            assertAppException(() -> imageService.recognize(photo), IngredientImageErrorCode.VISION_NOT_CONFIGURED);
        }
        verifyNoInteractions(imagePreprocessor, loyaltyService, visionClient);
    }

    // UTCID15
    @Test
    void recognize_nothingDetected_shouldReturnEmptyListKeepChargeAndSkipAllergens() {
        givenReadyToRecognize();
        givenDetected();

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.ingredients()).isEmpty();
        assertThat(response.pointsCharged()).isEqualTo(PRICE);
        assertThat(response.remainingDailyQuota()).isEqualTo(4);
        verify(loyaltyService).chargeForAi(customer.getId(), AiFeature.INGREDIENT_IMAGE);
        verify(loyaltyService, never()).refundAiError(any(), anyString());
        verifyNoInteractions(allergenWarningHelper);
    }

    // UTCID16
    @Test
    void recognize_countedAmountWithCatalogUnit_shouldReturnQuantityAndUnit() {
        givenReadyToRecognize();
        givenDetected(detected("Egg", "Trứng gà", "3", "quả"));
        givenResolved("Egg", egg);
        Map<String, MeasurementUnit> index = givenUnitIndex();
        when(catalogItemResolver.resolveUnit("quả", index)).thenReturn(Optional.of(eggUnit));

        Item item = imageService.recognize(photo).ingredients().getFirst();

        assertThat(item.quantity()).isEqualByComparingTo("3");
        assertThat(item.unitId()).isEqualTo(eggUnit.getId());
        assertThat(item.unitName()).isEqualTo("quả");
        assertThat(item.quantityText()).isEqualTo("3 quả");
    }

    // UTCID17
    @Test
    void recognize_unmatchedIngredientWithUnknownUnit_shouldKeepQuantityAndRawText() {
        givenReadyToRecognize();
        givenDetected(detected("Mystery herb", "", "5", "bunch"));
        when(ingredientResolver.resolveExact("Mystery herb")).thenReturn(Optional.empty());
        when(ingredientResolver.resolveExact("")).thenReturn(Optional.empty());
        when(lookupService.searchAll(List.of("Mystery herb"), 3)).thenReturn(Map.of());
        Map<String, MeasurementUnit> index = givenUnitIndex();
        when(catalogItemResolver.resolveUnit("bunch", index)).thenReturn(Optional.empty());

        Item item = imageService.recognize(photo).ingredients().getFirst();

        assertThat(item.matched()).isFalse();
        assertThat(item.quantity()).isEqualByComparingTo("5");
        assertThat(item.unitId()).isNull();
        assertThat(item.unitName()).isNull();
        assertThat(item.quantityText()).isEqualTo("5 bunch");
    }

    // UTCID18
    @Test
    void recognize_noAmountDetected_shouldLeaveAmountEmptyAndSkipUnitLookup() {
        givenReadyToRecognize();
        givenDetected(detected("Flour", "Bột mì", false));
        givenResolved("Flour", flour);

        Item item = imageService.recognize(photo).ingredients().getFirst();

        assertThat(item.quantity()).isNull();
        assertThat(item.unitId()).isNull();
        assertThat(item.unitName()).isNull();
        assertThat(item.quantityText()).isNull();
        verify(catalogItemResolver, never()).unitIndex(anyBoolean());
    }

    // UTCID19
    @Test
    void recognize_twoNamesForOneIngredient_shouldKeepAmountWithCatalogUnitWithoutAddingUp() {
        givenReadyToRecognize();
        givenDetected(detected("Egg", "Trứng", "2", "carton"), detected("Chicken egg", "Trứng gà", "3", "quả"));
        givenResolved("Egg", egg);
        givenResolved("Chicken egg", egg);
        Map<String, MeasurementUnit> index = givenUnitIndex();
        when(catalogItemResolver.resolveUnit("carton", index)).thenReturn(Optional.empty());
        when(catalogItemResolver.resolveUnit("quả", index)).thenReturn(Optional.of(eggUnit));

        List<Item> items = imageService.recognize(photo).ingredients();

        assertThat(items).hasSize(1);
        assertThat(items.getFirst().quantity()).isEqualByComparingTo("3");
        assertThat(items.getFirst().unitId()).isEqualTo(eggUnit.getId());
        assertThat(items.getFirst().quantityText()).isEqualTo("3 quả");
    }

    // UTCID20
    @Test
    void recognize_matchedIngredientWithMyAllergen_shouldWarnOnThatItem() {
        givenReadyToRecognize();
        givenDetected(detected("Butter", "Bơ", false), detected("Sugar", "Đường", false), detected("Rare spice", "", false));
        givenResolved("Butter", butter);
        givenResolved("Sugar", sugar);
        when(ingredientResolver.resolveExact("Rare spice")).thenReturn(Optional.empty());
        when(ingredientResolver.resolveExact("")).thenReturn(Optional.empty());
        when(lookupService.searchAll(List.of("Rare spice"), 3)).thenReturn(Map.of());
        AllergenResponse dairy = new AllergenResponse(UUID.randomUUID(), "Sữa", null, true);
        when(allergenWarningHelper.byIngredient(List.of(butter.getId(), sugar.getId())))
                .thenReturn(Map.of(butter.getId(), List.of(dairy)));
        when(allergenWarningHelper.customerAllergenIds(customer.getId())).thenReturn(Set.of(dairy.id()));

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        assertThat(response.ingredients()).hasSize(3);
        assertThat(response.ingredients().get(0).allergens()).containsExactly(dairy);
        assertThat(response.ingredients().get(0).myAllergenWarnings()).containsExactly(dairy);
        assertThat(response.ingredients().get(1).allergens()).isEmpty();
        assertThat(response.ingredients().get(2).matched()).isFalse();
        assertThat(response.ingredients().get(2).allergens()).isEmpty();
    }

    // UTCID21
    @Test
    void recognize_vegetarianCustomer_shouldTagMatchedItemsAndWarnOnlyOnNonVegetarianOnes() {
        customer.setDietPreference(DietPreference.LACTO_OVO_VEGETARIAN);
        Ingredient gelatin = Ingredient.builder().id(UUID.randomUUID()).name("Gelatin")
                .vegetarianStatus(VegetarianStatus.NON_VEGETARIAN).build();
        Ingredient milk = Ingredient.builder().id(UUID.randomUUID()).name("Sữa tươi")
                .vegetarianStatus(VegetarianStatus.VEGETARIAN).build();
        givenReadyToRecognize();
        // "Gelatin" and "Gelatin powder" are two names for one ingredient: merged into one row that keeps the tag.
        givenDetected(detected("Gelatin", "Gelatin", false), detected("Milk", "Sữa tươi", false),
                detected("Sugar", "Đường", false), detected("Rare spice", "", false),
                detected("Gelatin powder", "Bột gelatin", true));
        givenResolved("Gelatin", gelatin);
        givenResolved("Gelatin powder", gelatin);
        givenResolved("Milk", milk);
        givenResolved("Sugar", sugar);
        when(ingredientResolver.resolveExact("Rare spice")).thenReturn(Optional.empty());
        when(ingredientResolver.resolveExact("")).thenReturn(Optional.empty());
        when(lookupService.searchAll(List.of("Rare spice"), 3)).thenReturn(Map.of());

        IngredientImageRecognitionResponse response = imageService.recognize(photo);

        // Gelatin is NON_VEGETARIAN (warning), Sữa tươi VEGETARIAN, Đường not tagged yet; unmatched items have no tag.
        assertThat(response.ingredients())
                .extracting(IngredientImageRecognitionResponse.Item::ingredientName,
                        IngredientImageRecognitionResponse.Item::vegetarianStatus,
                        IngredientImageRecognitionResponse.Item::notVegetarianWarning)
                .containsExactly(
                        tuple("Gelatin", VegetarianStatus.NON_VEGETARIAN, true),
                        tuple("Sữa tươi", VegetarianStatus.VEGETARIAN, false),
                        tuple("Đường", VegetarianStatus.UNKNOWN, false),
                        tuple(null, null, false));
        assertThat(response.ingredients().get(0).uncertain()).isTrue();

        // The same image for a customer who is not vegetarian: tags are shown, no warning.
        customer.setDietPreference(DietPreference.NONE);
        assertThat(imageService.recognize(photo).ingredients())
                .extracting(IngredientImageRecognitionResponse.Item::vegetarianStatus,
                        IngredientImageRecognitionResponse.Item::notVegetarianWarning)
                .containsExactly(tuple(VegetarianStatus.NON_VEGETARIAN, false), tuple(VegetarianStatus.VEGETARIAN, false),
                        tuple(VegetarianStatus.UNKNOWN, false), tuple(null, false));
    }
}
