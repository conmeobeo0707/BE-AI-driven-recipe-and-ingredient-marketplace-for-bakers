package com.manhnv.capstonebakerai.suggestion.service;

import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.github.benmanes.caffeine.cache.Cache;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenWarningHelper;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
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
import com.manhnv.capstonebakerai.suggestion.exception.IngredientImageErrorCode;
import com.manhnv.capstonebakerai.suggestion.helper.IngredientImagePreprocessor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
public class IngredientImageServiceImpl implements IngredientImageService {

    private static final long SLOT_WAIT_SECONDS = 10;

    private static final ZoneId QUOTA_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final CustomerRepository customerRepository;

    private final IngredientVisionProperties properties;

    private final IngredientImagePreprocessor imagePreprocessor;

    private final GroqIngredientVisionClient visionClient;

    private final IngredientNormalizer ingredientNormalizer;

    private final IngredientResolver ingredientResolver;
    private final IngredientLookupService lookupService;

    private final LoyaltyService loyaltyService;

    private final PaidAiRunner paidAiRunner;

    private final AllergenWarningHelper allergenWarningHelper;

    private final CatalogItemResolver catalogItemResolver;

    private final Semaphore recognitionSlots = new Semaphore(2);

    // Key is "<userId>:<date>", so the count starts again at midnight; entries outlive their day by a margin.
    private final Cache<String, AtomicInteger> dailyUsage = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(Duration.ofHours(25))
            .build();

    @Override
    public IngredientImageRecognitionResponse recognize(
            MultipartFile file
    ) {
        UUID userId = SecurityUtils.getCurrentUserId();

        Customer customer = customerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new AppException(
                        CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND
                ));
        UUID customerId = customer.getId();

        if (!properties.isEnabled()
                || properties.getApiKey() == null
                || properties.getApiKey().isBlank()
                || properties.getModel() == null
                || properties.getModel().isBlank()) {
            throw new AppException(
                    IngredientImageErrorCode.VISION_NOT_CONFIGURED
            );
        }

        // Validate the image first so an invalid file does not use up the customer's quota.
        String dataUrl = imagePreprocessor.toDataUrl(file);

        AtomicInteger usage = consumeDailyQuota(userId);

        List<DetectedIngredient> detectedIngredients;
        try {
            detectedIngredients = paidAiRunner.run(
                    customerId,
                    AiFeature.INGREDIENT_IMAGE,
                    () -> recognizeWithSlot(dataUrl),
                    IngredientImageServiceImpl::isRefused
            );
        } catch (AppException exception) {
            // The customer got no result (busy, network, timeout, Groq-side error or an unusable answer):
            // give the attempt back. A refused image keeps the attempt so it cannot be retried for free.
            if (exception.getErrorCode() != IngredientImageErrorCode.VISION_REFUSED) {
                usage.decrementAndGet();
            }
            throw exception;
        } catch (RuntimeException exception) {
            usage.decrementAndGet();
            throw exception;
        }

        return toResponse(
                customerId,
                customer.isVegetarian(),
                detectedIngredients,
                Math.max(0, properties.getDailyLimit() - usage.get()),
                loyaltyService.priceOf(AiFeature.INGREDIENT_IMAGE),
                loyaltyService.getBalance(customerId)
        );
    }

    private List<DetectedIngredient> recognizeWithSlot(String dataUrl) {
        acquireSlot();
        try {
            return visionClient.recognize(dataUrl);
        } finally {
            recognitionSlots.release();
        }
    }

    private static boolean isRefused(RuntimeException exception) {
        return exception instanceof AppException appException
                && appException.getErrorCode() == IngredientImageErrorCode.VISION_REFUSED;
    }

    private AtomicInteger consumeDailyQuota(UUID userId) {
        String key = userId + ":" + LocalDate.now(QUOTA_ZONE);
        AtomicInteger usage = dailyUsage.get(key, ignored -> new AtomicInteger());

        if (usage.incrementAndGet() > properties.getDailyLimit()) {
            usage.decrementAndGet();
            throw new AppException(
                    IngredientImageErrorCode.IMAGE_RATE_LIMIT_EXCEEDED,
                    "You have used all " + properties.getDailyLimit()
                            + " image recognitions for today. Please try again tomorrow or enter ingredients manually"
            );
        }
        return usage;
    }

    private void acquireSlot() {
        try {
            if (!recognitionSlots.tryAcquire(SLOT_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new AppException(
                        IngredientImageErrorCode.VISION_UNAVAILABLE
                );
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AppException(
                    IngredientImageErrorCode.VISION_UNAVAILABLE
            );
        }
    }

    private IngredientImageRecognitionResponse toResponse(
            UUID customerId,
            boolean vegetarianCustomer,
            List<DetectedIngredient> detectedIngredients,
            int remainingDailyQuota,
            int pointsCharged,
            int pointsBalance
    ) {
        // Units are only looked up when the model returned at least one amount with a unit.
        Map<String, MeasurementUnit> unitIndex = detectedIngredients.stream().anyMatch(item -> item.unit() != null)
                ? catalogItemResolver.unitIndex(true)
                : Map.of();

        Map<String, DetectedIngredient> uniqueNames = new LinkedHashMap<>();

        for (DetectedIngredient item : detectedIngredients) {
            String normalized = ingredientNormalizer.normalize(item.name());

            if (normalized.isBlank()) {
                continue;
            }

            uniqueNames.merge(normalized, item, this::mergeDetected);
        }

        // Matched items are keyed by ingredient ID so two names for the same ingredient become one row.
        Map<String, IngredientImageRecognitionResponse.Item> items = new LinkedHashMap<>();
        List<DetectedIngredient> unmatched = new ArrayList<>();

        for (DetectedIngredient item : uniqueNames.values()) {
            Optional<Ingredient> resolved = ingredientResolver.resolveExact(item.name())
                    .or(() -> ingredientResolver.resolveExact(item.nameVi()));

            if (resolved.isEmpty()) {
                unmatched.add(item);
                continue;
            }

            Ingredient ingredient = resolved.get();
            Amount amount = amountOf(item, unitIndex);
            items.merge(
                    ingredient.getId().toString(),
                    new IngredientImageRecognitionResponse.Item(
                            item.name(),
                            item.nameVi(),
                            item.uncertain(),
                            true,
                            ingredient.getId(),
                            ingredient.getName(),
                            List.of(),
                            List.of(),
                            List.of(),
                            amount.quantity(),
                            amount.unitId(),
                            amount.unitName(),
                            amount.text(),
                            ingredient.getVegetarianStatus(),
                            vegetarianCustomer && ingredient.getVegetarianStatus() == VegetarianStatus.NON_VEGETARIAN
                    ),
                    (first, second) -> {
                        // Two names for one ingredient are usually the same items seen twice, so the
                        // amounts are not added up: keep the better one (catalog unit first).
                        IngredientImageRecognitionResponse.Item kept = betterAmount(first, second);
                        return new IngredientImageRecognitionResponse.Item(
                                first.observedName(),
                                first.vietnameseName(),
                                first.uncertain() || second.uncertain(),
                                true,
                                first.ingredientId(),
                                first.ingredientName(),
                                List.of(),
                                List.of(),
                                List.of(),
                                kept.quantity(),
                                kept.unitId(),
                                kept.unitName(),
                                kept.quantityText(),
                                first.vegetarianStatus(),
                                first.notVegetarianWarning()
                        );
                    }
            );
        }

        List<String> lookupNames = new ArrayList<>();
        for (DetectedIngredient item : unmatched) {
            lookupNames.add(item.name());
            if (!item.nameVi().isBlank()) {
                lookupNames.add(item.nameVi());
            }
        }
        Map<String, List<IngredientCandidate>> candidates = lookupService.searchAll(lookupNames, 3);

        for (DetectedIngredient item : unmatched) {
            List<IngredientCandidate> found = candidates.getOrDefault(item.name(), List.of());
            if (found.isEmpty()) {
                found = candidates.getOrDefault(item.nameVi(), List.of());
            }
            Amount amount = amountOf(item, unitIndex);
            items.put(
                    "unmatched:" + ingredientNormalizer.normalize(item.name()),
                    new IngredientImageRecognitionResponse.Item(
                            item.name(),
                            item.nameVi(),
                            item.uncertain(),
                            false,
                            null,
                            null,
                            found,
                            List.of(),
                            List.of(),
                            amount.quantity(),
                            amount.unitId(),
                            amount.unitName(),
                            amount.text()
                    )
            );
        }

        return new IngredientImageRecognitionResponse(
                remainingDailyQuota,
                pointsCharged,
                pointsBalance,
                withAllergens(customerId, List.copyOf(items.values()))
        );
    }

    // Matched items get their ingredient's allergens and, as a warning, the ones the customer declared.
    private List<IngredientImageRecognitionResponse.Item> withAllergens(
            UUID customerId,
            List<IngredientImageRecognitionResponse.Item> items
    ) {
        List<UUID> matchedIds = items.stream()
                .map(IngredientImageRecognitionResponse.Item::ingredientId)
                .filter(Objects::nonNull)
                .toList();
        if (matchedIds.isEmpty()) {
            return items;
        }
        Map<UUID, List<AllergenResponse>> allergensByIngredient = allergenWarningHelper.byIngredient(matchedIds);
        Set<UUID> myAllergenIds = allergenWarningHelper.customerAllergenIds(customerId);
        return items.stream().map(item -> {
            if (item.ingredientId() == null) {
                return item;
            }
            List<AllergenResponse> allergens = AllergenWarningHelper.union(List.of(item.ingredientId()), allergensByIngredient);
            return new IngredientImageRecognitionResponse.Item(item.observedName(), item.vietnameseName(), item.uncertain(),
                    item.matched(), item.ingredientId(), item.ingredientName(), item.candidates(),
                    allergens, AllergenWarningHelper.mine(allergens, myAllergenIds),
                    item.quantity(), item.unitId(), item.unitName(), item.quantityText(),
                    item.vegetarianStatus(), item.notVegetarianWarning());
        }).toList();
    }

    private DetectedIngredient mergeDetected(
            DetectedIngredient first,
            DetectedIngredient second
    ) {
        DetectedIngredient withAmount = first.quantity() != null ? first : second;
        return new DetectedIngredient(
                first.name(),
                first.nameVi().isBlank() ? second.nameVi() : first.nameVi(),
                first.uncertain() || second.uncertain(),
                withAmount.quantity(),
                withAmount.unit()
        );
    }

    private record Amount(BigDecimal quantity, UUID unitId, String unitName, String text) {
        static final Amount NONE = new Amount(null, null, null, null);
    }

    // The model's unit word is matched to the catalog through unit names and aliases ("gram" -> "g").
    // An unknown unit keeps the number and the raw words so the customer only has to pick the unit.
    private Amount amountOf(DetectedIngredient item, Map<String, MeasurementUnit> unitIndex) {
        if (item.quantity() == null) {
            return Amount.NONE;
        }
        String text = item.unit() == null
                ? item.quantity().toPlainString()
                : item.quantity().toPlainString() + " " + item.unit();
        return catalogItemResolver.resolveUnit(item.unit(), unitIndex)
                .map(unit -> new Amount(item.quantity(), unit.getId(), unit.getName(), text))
                .orElseGet(() -> new Amount(item.quantity(), null, null, text));
    }

    private static IngredientImageRecognitionResponse.Item betterAmount(
            IngredientImageRecognitionResponse.Item first,
            IngredientImageRecognitionResponse.Item second
    ) {
        if (first.unitId() != null) {
            return first;
        }
        if (second.unitId() != null) {
            return second;
        }
        return first.quantity() != null ? first : second;
    }
}
