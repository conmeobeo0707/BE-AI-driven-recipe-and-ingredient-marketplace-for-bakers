package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.product.dtos.ProductUnitRequest;
import com.manhnv.capstonebakerai.product.dtos.ProductUpsertRequest;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.exception.ProductErrorCode;
import com.manhnv.capstonebakerai.product.repository.ChildProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductCategoryRepository;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductUnitRepository;
import com.manhnv.capstonebakerai.product.repository.UnitPriceHistoryRepository;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ProductImageTest {
    private static final String IMAGE_KEY = "media/images/product.jpg";
    private static final String IMAGE_URL = "https://cdn.example.com/" + IMAGE_KEY;
    private static final ProductUnitRequest BASE_UNIT =
            new ProductUnitRequest(null, "kg", BigDecimal.ONE, true, true, BigDecimal.TEN, null, 1000);

    private final ProductRepository products = mock(ProductRepository.class);
    private final ProductUnitRepository units = mock(ProductUnitRepository.class);
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final R2StorageService storage = mock(R2StorageService.class);
    private final ProductService service = new ProductServiceImpl(products, units, mock(ChildProductRepository.class),
            mock(UnitPriceHistoryRepository.class), mock(ProductCategoryRepository.class),
            mock(StockLotRepository.class), mediaRepository, storage);

    @Test
    void create_attachesUploadedMediaAndSavesItsUrl() {
        Media image = stubUploadedImage();
        UUID productId = UUID.randomUUID();
        when(products.save(any(Product.class))).thenAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            saved.setProductId(productId);
            when(products.findById(productId)).thenReturn(Optional.of(saved));
            return saved;
        });
        when(units.save(any(ProductUnit.class))).thenAnswer(invocation -> invocation.getArgument(0));
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        try {
            assertThat(service.create(request(List.of(BASE_UNIT))).imgUrl()).isEqualTo(IMAGE_URL);
        } finally {
            TestAuth.anonymous();
        }

        assertThat(image.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(image.getTempSince()).isNull();
    }

    @Test
    void update_attachesReplacementImage() {
        Media replacement = stubUploadedImage();
        Product product = new Product();
        product.setProductId(UUID.randomUUID());
        product.setSku("SKU-1");
        product.setImgUrl("https://cdn.example.com/media/images/old.jpg");
        when(products.lockProducts(List.of(product.getProductId()))).thenReturn(List.of(product));
        when(products.save(product)).thenReturn(product);

        assertThat(service.update(product.getProductId(), request(null)).imgUrl()).isEqualTo(IMAGE_URL);
        assertThat(replacement.getStatus()).isEqualTo(MediaStatus.ATTACHED);
    }

    @Test
    void create_rejectsPurgedUpload() {
        when(storage.publicObjectKey(IMAGE_URL)).thenReturn(Optional.of(IMAGE_KEY));

        assertThatThrownBy(() -> service.create(request(List.of(BASE_UNIT))))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ProductErrorCode.PRODUCT_IMAGE_UNAVAILABLE);
        verify(products, never()).save(any());
    }

    private Media stubUploadedImage() {
        Media image = Media.builder().type(MediaType.IMAGE).status(MediaStatus.TEMP)
                .tempSince(Instant.now()).url(IMAGE_URL).build();
        when(mediaRepository.findByUrlForUpdate(IMAGE_URL)).thenReturn(Optional.of(image));
        return image;
    }

    private ProductUpsertRequest request(List<ProductUnitRequest> productUnits) {
        return new ProductUpsertRequest("SKU-1", "Sugar", null, null, IMAGE_URL, null,
                null, null, null, null, null, false, productUnits, null);
    }
}
