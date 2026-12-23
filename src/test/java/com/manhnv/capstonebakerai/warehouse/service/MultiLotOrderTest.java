package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.expense.service.ExpenseVoucherService;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.order.dto.request.CreateOrderRequest;
import com.manhnv.capstonebakerai.order.dto.request.OrderItemRequest;
import com.manhnv.capstonebakerai.order.dto.response.OrderResponse;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.enums.PaymentMethod;
import com.manhnv.capstonebakerai.order.mapper.OrderMapperImpl;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import com.manhnv.capstonebakerai.order.service.OrderHistoryService;
import com.manhnv.capstonebakerai.order.service.OrderServiceImpl;
import com.manhnv.capstonebakerai.payment.service.PaymentService;
import com.manhnv.capstonebakerai.product.dtos.InventoryProduct;
import com.manhnv.capstonebakerai.product.dtos.InventoryUnit;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductUnitRepository;
import com.manhnv.capstonebakerai.product.service.ProductService;
import com.manhnv.capstonebakerai.quote.service.RequestQuoteService;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.shipment.service.ShipmentService;
import com.manhnv.capstonebakerai.shipment.service.ShippingRateService;
import com.manhnv.capstonebakerai.support.repository.SupportRequestRepository;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import com.manhnv.capstonebakerai.voucher.service.VoucherService;
import com.manhnv.capstonebakerai.warehouse.dto.ExpiryDiscountAvailability;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.entity.StockOutItem;
import com.manhnv.capstonebakerai.warehouse.entity.StockOutNote;
import com.manhnv.capstonebakerai.warehouse.entity.StockReservation;
import com.manhnv.capstonebakerai.warehouse.entity.StockReservationItem;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.enums.StockOutType;
import com.manhnv.capstonebakerai.warehouse.enums.StockReservationStatus;
import com.manhnv.capstonebakerai.warehouse.repository.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MultiLotOrderTest {
    private static final int PACK_PRICE = 50_000;
    private static final int BOX_PRICE = 1_180_000;
    private static final int PACKS_PER_BOX = 24;
    private static final int SHIPPING_FEE = 15_700;
    private static final String RATE_ID = "STANDARD";

    // Use real pricing, reservation and stock-out services. Repositories and external services are mocked.
    @ParameterizedTest(name = "{0} | {1}")
    @MethodSource("multiLotOrders")
    void chargesTheExpectedAmountAndDeductsTheExpectedQuantityFromEachLot(PaymentMethod method, Scenario scenario) {
        Fixture fixture = new Fixture(scenario);

        OrderResponse created = fixture.create(method, scenario.quantity());

        assertPrices(created, scenario);
        verify(fixture.payments).createPending(created.id(), method, money(scenario.subtotal() + SHIPPING_FEE));
        if (method == PaymentMethod.PAYOS) {
            assertThat(created.status()).isEqualTo(OrderStatus.AWAITING_PAYMENT);
            assertThat(fixture.reservation.getStatus()).isEqualTo(StockReservationStatus.ACTIVE);
            assertThat(fixture.reservedQuantities()).containsExactlyInAnyOrderEntriesOf(fixture.expectedDeductions());
            assertThat(fixture.lots).extracting(lot -> lot.getCurrentQuantity().intValueExact())
                    .containsExactlyElementsOf(scenario.initialQuantities());
            assertThat(fixture.postedItems).isEmpty();
            verify(fixture.inventoryProducts, never()).adjustInventoryStock(anyMap());

            fixture.orders.markPaidOrderPending(created.id());
            fixture.orders.markPaidOrderPending(created.id());
            assertThat(fixture.reservation.getStatus()).isEqualTo(StockReservationStatus.CONSUMED);
        } else {
            assertThat(created.status()).isEqualTo(OrderStatus.PENDING);
        }

        assertThat(fixture.stockOutNote.getStatus()).isEqualTo(NoteStatus.COMPLETED);
        assertThat(fixture.stockOutNote.getReferenceOrderId()).isEqualTo(created.id());
        assertThat(fixture.postedQuantities()).containsExactlyInAnyOrderEntriesOf(fixture.expectedDeductions());
        assertThat(fixture.postedItems).allMatch(item -> item.getUnitId().equals(fixture.baseUnitId));
        for (int i = 0; i < fixture.lots.size(); i++) {
            StockLot lot = fixture.lots.get(i);
            int remaining = scenario.initialQuantities().get(i) - scenario.deductions().get(i);
            assertThat(lot.getCurrentQuantity()).as("Remaining stock of %s", lot.getLotCode()).isEqualByComparingTo(money(remaining));
            assertThat(lot.getStatus()).isEqualTo(remaining == 0 ? LotStatus.EMPTY : LotStatus.STORAGE);
        }
        int totalDeducted = scenario.deductions().stream().mapToInt(Integer::intValue).sum();
        verify(fixture.inventoryProducts).adjustInventoryStock(argThat(deltas ->
                deltas.size() == 1 && deltas.containsKey(fixture.productId)
                        && money(-totalDeducted).compareTo(deltas.get(fixture.productId)) == 0));
        verify(fixture.payments, times(1)).createPending(any(), any(), any());

        OrderResponse detail = fixture.orders.getForStaff(created.id());
        assertThat(detail.status()).isEqualTo(OrderStatus.PENDING);
        assertPrices(detail, scenario);
    }

    private static Stream<Arguments> multiLotOrders() {
        List<Scenario> scenarios = List.of(
                new Scenario("24 packs with 12 discounted packs", false, 24,
                        List.of(12, 0, 32), List.of(12, 0, 12), 12, 1_080_000),
                new Scenario("1 box with 1 eligible pack", true, 1,
                        List.of(1, 0, 32), List.of(1, 0, 23), 0, BOX_PRICE),
                new Scenario("1 box with half of its packs eligible", true, 1,
                        List.of(12, 0, 32), List.of(12, 0, 12), 0, BOX_PRICE),
                new Scenario("1 discounted box supplied by two eligible lots", true, 1,
                        List.of(10, 14, 32), List.of(10, 14, 0), 1, 944_000),
                new Scenario("2 boxes with one discounted box and one regular box", true, 2,
                        List.of(10, 14, 32), List.of(10, 14, 24), 1, 2_124_000));
        return Stream.of(PaymentMethod.COD, PaymentMethod.PAYOS)
                .flatMap(method -> scenarios.stream().map(scenario -> Arguments.of(method, scenario)));
    }

    private static void assertPrices(OrderResponse order, Scenario scenario) {
        assertThat(order.items()).singleElement().satisfies(item -> {
            assertThat(item.quantity()).isEqualTo(scenario.quantity());
            assertThat(item.unitPrice()).isEqualByComparingTo(money(scenario.boxed() ? BOX_PRICE : PACK_PRICE));
            assertThat(item.lineTotal()).isEqualByComparingTo(money(scenario.subtotal()));
            if (scenario.discountedUnits() == 0) {
                assertThat(item.expiryDiscountQuantity()).isNull();
                assertThat(item.expiryDiscountUnitPrice()).isNull();
            } else {
                assertThat(item.expiryDiscountQuantity()).isEqualTo(scenario.discountedUnits());
                assertThat(item.expiryDiscountUnitPrice())
                        .isEqualByComparingTo(money(scenario.boxed() ? 944_000 : 40_000));
            }
        });
        assertThat(order.productsPrice()).isEqualByComparingTo(money(scenario.subtotal()));
        assertThat(order.shippingFee()).isEqualByComparingTo(money(SHIPPING_FEE));
        assertThat(order.total()).isEqualByComparingTo(money(scenario.subtotal() + SHIPPING_FEE));
    }

    private static BigDecimal money(int value) {
        return BigDecimal.valueOf(value);
    }

    private record Scenario(String description, boolean boxed, int quantity, List<Integer> initialQuantities,
            List<Integer> deductions, int discountedUnits, int subtotal) {
        @Override
        public String toString() {
            return description;
        }
    }

    private static final class Fixture {
        private final UUID productId = UUID.randomUUID();
        private final UUID baseUnitId = UUID.randomUUID();
        private final UUID orderId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();
        private final ProductService inventoryProducts = mock(ProductService.class);
        private final PaymentService payments = mock(PaymentService.class);
        private final StockLotRepository lotRepository = mock(StockLotRepository.class);
        private final List<StockLot> lots;
        private final List<StockOutItem> postedItems = new ArrayList<>();
        private final Scenario scenario;
        private final UUID saleUnitId;
        private final OrderServiceImpl orders;
        private List<StockOutItem> pendingItems = List.of();
        private StockOutNote stockOutNote;
        private StockReservation reservation;
        private List<StockReservationItem> reservationItems = List.of();
        private Order savedOrder;

        private Fixture(Scenario scenario) {
            this.scenario = scenario;
            saleUnitId = scenario.boxed() ? UUID.randomUUID() : baseUnitId;
            lots = List.of(lot("NEAR-1", 2, scenario.initialQuantities().get(0)),
                    lot("NEAR-2", 4, scenario.initialQuantities().get(1)),
                    lot("FRESH", 20, scenario.initialQuantities().get(2)));
            stubLotRepository();
            stubInventoryProducts();
            var inventory = new InventoryServiceImpl(stockOutService(), lotRepository);
            orders = orderService(inventory);
        }

        private StockLot lot(String code, int daysToExpiry, int quantity) {
            var lot = new StockLot();
            lot.setLotId(UUID.randomUUID());
            lot.setProductId(productId);
            lot.setLotCode(code);
            lot.setStatus(quantity == 0 ? LotStatus.EMPTY : LotStatus.STORAGE);
            lot.setExpiryDate(VnTime.today().plusDays(daysToExpiry));
            lot.setCurrentQuantity(money(quantity));
            lot.setUnitCost(money(20_000));
            return lot;
        }

        private void stubLotRepository() {
            Map<UUID, StockLot> byId = lots.stream().collect(Collectors.toMap(StockLot::getLotId, Function.identity()));
            when(lotRepository.findById(any())).thenAnswer(call -> Optional.ofNullable(byId.get(call.getArgument(0))));
            when(lotRepository.lockByLotIds(anyCollection())).thenAnswer(call -> {
                List<UUID> ids = new ArrayList<>(call.<List<UUID>>getArgument(0));
                // The database lock query is ordered by ID, independent of expiry.
                ids.sort(Comparator.naturalOrder());
                return ids.stream().map(byId::get).collect(Collectors.toCollection(ArrayList::new));
            });
            when(lotRepository.findSaleableLots(eq(productId), eq(LotStatus.STORAGE), any()))
                    .thenAnswer(call -> {
                        LocalDate earliestAllowed = call.getArgument(2);
                        return lots.stream().filter(lot -> lot.getStatus() == LotStatus.STORAGE)
                                .filter(lot -> !lot.getExpiryDate().isBefore(earliestAllowed)).toList();
                    });
            var availability = mock(ExpiryDiscountAvailability.class);
            when(availability.getDiscountQuantity()).thenReturn(money(
                    scenario.initialQuantities().get(0) + scenario.initialQuantities().get(1)));
            when(lotRepository.expiryDiscountAvailability(eq(productId), any(), any(), any())).thenReturn(availability);
        }

        private void stubInventoryProducts() {
            var baseUnit = new InventoryUnit(baseUnitId, productId, BigDecimal.ONE, true, "Pack");
            when(inventoryProducts.getActiveInventoryUnit(productId, baseUnitId)).thenReturn(baseUnit);
            if (scenario.boxed()) {
                when(inventoryProducts.getActiveInventoryUnit(productId, saleUnitId))
                        .thenReturn(new InventoryUnit(saleUnitId, productId, money(PACKS_PER_BOX), false, "Box"));
            }
            when(inventoryProducts.getActiveBaseInventoryUnit(productId)).thenReturn(baseUnit);
            when(inventoryProducts.getSaleRequirements(productId)).thenReturn(Map.of(productId, BigDecimal.ONE));
            int stockQuantity = scenario.initialQuantities().stream().mapToInt(Integer::intValue).sum();
            when(inventoryProducts.lockInventoryProducts(anyCollection())).thenReturn(
                    List.of(new InventoryProduct(productId, money(stockQuantity), false, ProductStatus.ACTIVE, "Test product")));
        }

        private StockOutServiceImpl stockOutService() {
            var notes = mock(StockOutNoteRepository.class);
            when(notes.save(any(StockOutNote.class))).thenAnswer(call -> {
                stockOutNote = call.getArgument(0);
                if (stockOutNote.getNoteId() == null) stockOutNote.setNoteId(UUID.randomUUID());
                return stockOutNote;
            });
            when(notes.lockByReferenceOrderIdAndType(orderId, StockOutType.SALE))
                    .thenAnswer(call -> Optional.ofNullable(stockOutNote));

            var items = mock(StockOutItemRepository.class);
            when(items.saveAll(anyList())).thenAnswer(call -> {
                pendingItems = call.getArgument(0);
                return pendingItems;
            });
            when(items.findByNoteIdOrderByItemId(any())).thenAnswer(call -> pendingItems);
            when(items.save(any(StockOutItem.class))).thenAnswer(call -> {
                StockOutItem item = call.getArgument(0);
                postedItems.add(item);
                return item;
            });

            var reservations = mock(StockReservationRepository.class);
            when(reservations.lockByOrderId(orderId)).thenAnswer(call -> Optional.ofNullable(reservation));
            when(reservations.save(any(StockReservation.class))).thenAnswer(call -> {
                reservation = call.getArgument(0);
                reservation.setReservationId(UUID.randomUUID());
                return reservation;
            });
            var allocations = mock(StockReservationItemRepository.class);
            when(allocations.saveAll(anyList())).thenAnswer(call -> {
                reservationItems = call.getArgument(0);
                return reservationItems;
            });
            when(allocations.findByReservationReservationIdOrderByProductIdAscLotIdAsc(any()))
                    .thenAnswer(call -> reservationItems);

            var stocktakeItems = mock(StocktakeItemRepository.class);
            var support = new WarehouseSupport(inventoryProducts, stocktakeItems, lotRepository);
            return new StockOutServiceImpl(notes, items, lotRepository, support, inventoryProducts,
                    mock(StockTransactionService.class), mock(StocktakeNoteRepository.class),
                    stocktakeItems, mock(UserRepository.class), reservations, allocations);
        }

        private OrderServiceImpl orderService(InventoryService inventory) {
            var orderRepository = mock(OrderRepository.class);
            when(orderRepository.save(any(Order.class))).thenAnswer(call -> {
                savedOrder = call.getArgument(0);
                savedOrder.setId(orderId);
                return savedOrder;
            });
            when(orderRepository.findByIdForUpdate(orderId)).thenAnswer(call -> Optional.ofNullable(savedOrder));
            when(orderRepository.findWithItemsById(orderId)).thenAnswer(call -> Optional.ofNullable(savedOrder));

            var customers = mock(CustomerRepository.class);
            var user = User.builder().userId(userId).build();
            when(customers.findByUserId(userId)).thenReturn(Optional.of(
                    Customer.builder().id(UUID.randomUUID()).user(user).build()));

            var product = new Product();
            product.setProductId(productId);
            product.setName("Cocoa powder");
            product.setSku("COCOA");
            product.setExpiryDiscountWithinDays(7);
            product.setExpiryDiscountPercent(money(20));
            var productRepository = mock(ProductRepository.class);
            when(productRepository.findAllById(List.of(productId))).thenReturn(List.of(product));

            var unit = new ProductUnit();
            unit.setUnitId(saleUnitId);
            unit.setProductId(productId);
            unit.setUnitName(scenario.boxed() ? "Box" : "Pack");
            unit.setBase(!scenario.boxed());
            unit.setConversionFactor(money(scenario.boxed() ? PACKS_PER_BOX : 1));
            unit.setSellingPrice(money(scenario.boxed() ? BOX_PRICE : PACK_PRICE));
            unit.setWeightGram(scenario.boxed() ? 3600 : 150);
            var units = mock(ProductUnitRepository.class);
            when(units.findAllById(List.of(saleUnitId))).thenReturn(List.of(unit));

            var shipping = mock(ShippingRateService.class);
            when(shipping.requireRate(anyString(), anyString(), anyString(), anyInt(), any(), any(), eq(RATE_ID)))
                    .thenReturn(new ShippingRateResponse(RATE_ID, "Test carrier", null, "Standard", null,
                            BigDecimal.ZERO, money(SHIPPING_FEE), money(SHIPPING_FEE)));
            return new OrderServiceImpl(orderRepository, customers, productRepository, units, new OrderMapperImpl(),
                    mock(ShipmentService.class), shipping, payments, mock(VoucherService.class),
                    mock(OrderHistoryService.class), inventory, mock(LoyaltyService.class),
                    mock(ApplicationEventPublisher.class), mock(UserSummaryService.class), mock(RequestQuoteService.class),
                    mock(ExpenseVoucherService.class), mock(SupportRequestRepository.class));
        }

        private OrderResponse create(PaymentMethod method, int quantity) {
            return orders.createForCustomer(userId, new CreateOrderRequest(method, null, "Test customer", "0900000000",
                    "1", "11", "111", "Test street", "Test address", RATE_ID, null,
                    List.of(new OrderItemRequest(saleUnitId, quantity))));
        }

        private Map<UUID, Integer> expectedDeductions() {
            Map<UUID, Integer> expected = new HashMap<>();
            for (int i = 0; i < lots.size(); i++) {
                int quantity = scenario.deductions().get(i);
                if (quantity > 0) expected.put(lots.get(i).getLotId(), quantity);
            }
            return expected;
        }

        private Map<UUID, Integer> reservedQuantities() {
            return reservationItems.stream().collect(Collectors.toMap(StockReservationItem::getLotId,
                    item -> item.getQuantity().intValueExact()));
        }

        private Map<UUID, Integer> postedQuantities() {
            return postedItems.stream().collect(Collectors.toMap(StockOutItem::getLotId,
                    item -> item.getQuantity().intValueExact()));
        }
    }
}
