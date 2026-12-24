package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.warehouse.dto.StocktakeDetailResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StocktakeNoteResponse;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.entity.StocktakeItem;
import com.manhnv.capstonebakerai.warehouse.entity.StocktakeNote;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockOutNoteRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StocktakeItemRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StocktakeNoteRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StocktakeDisplayFieldsTest {
    private final UUID managerId = UUID.randomUUID();
    private final StocktakeNoteRepository notes = mock(StocktakeNoteRepository.class);
    private final StocktakeItemRepository items = mock(StocktakeItemRepository.class);
    private final StockLotRepository lots = mock(StockLotRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final StocktakeServiceImpl service = new StocktakeServiceImpl(
            notes, items, lots, mock(WarehouseSupport.class), mock(StockOutNoteRepository.class),
            users, mock(StockTransactionService.class));

    @BeforeEach
    void authenticateManager() {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(managerId.toString()).build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_MANAGER"))));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void assigneesCarryContactInfoAndOpenStocktakeCountFromOneQuery() {
        User busy = staff("Nguyễn Văn A", "a@example.com", "0901234567");
        User free = staff("Nguyễn Văn A", null, null);
        when(users.findByRoleInAndStatusOrderByCreatedAtDescUserIdAsc(List.of(Role.STAFF), UserStatus.ACTIVE))
                .thenReturn(List.of(busy, free));
        StocktakeNoteRepository.OpenCount row = mock(StocktakeNoteRepository.OpenCount.class);
        when(row.getUserId()).thenReturn(busy.getUserId());
        when(row.getTotal()).thenReturn(2L);
        when(notes.countOpenByHandler(List.of(busy.getUserId(), free.getUserId()))).thenReturn(List.of(row));

        List<StocktakeService.StaffAssignee> result = service.assignees();

        assertEquals(List.of(
                new StocktakeService.StaffAssignee(busy.getUserId(), "Nguyễn Văn A", "a@example.com", "0901234567", 2),
                new StocktakeService.StaffAssignee(free.getUserId(), "Nguyễn Văn A", null, null, 0)), result);
        verify(notes, times(1)).countOpenByHandler(anyCollection());
    }

    @Test
    void assigneesSkipCountQueryWhenThereIsNoStaff() {
        when(users.findByRoleInAndStatusOrderByCreatedAtDescUserIdAsc(List.of(Role.STAFF), UserStatus.ACTIVE))
                .thenReturn(List.of());

        assertTrue(service.assignees().isEmpty());
        verifyNoInteractions(notes);
    }

    @Test
    void detailNamesAreNullWhenUserOrLotOrProductIsGone() {
        UUID goneStaffId = UUID.randomUUID();
        StocktakeNote note = note(goneStaffId);
        User manager = user(managerId, "Trần Thị B");
        when(users.findAllById(List.of(goneStaffId, managerId))).thenReturn(List.of(manager));

        UUID productId = UUID.randomUUID();
        StocktakeItem kept = item(note, productId, UUID.randomUUID());
        StocktakeItem goneLot = item(note, productId, UUID.randomUUID());
        StockLot lot = new StockLot();
        lot.setLotId(kept.getLotId());
        lot.setLotCode("LOT-CFAE4B9C-DDF");
        when(lots.findAllById(anyCollection())).thenReturn(List.of(lot));
        StockLotRepository.ProductNameView product = mock(StockLotRepository.ProductNameView.class);
        when(product.getProductId()).thenReturn(productId);
        when(product.getName()).thenReturn("Bơ lạt Anchor");
        when(lots.findProductNames(List.of(productId))).thenReturn(List.of(product));
        when(notes.findById(note.getNoteId())).thenReturn(Optional.of(note));
        when(items.findByNoteIdOrderByItemId(note.getNoteId())).thenReturn(List.of(kept, goneLot));

        StocktakeDetailResponse detail = service.get(note.getNoteId());

        assertNull(detail.note().handleByName());
        assertEquals("Trần Thị B", detail.note().createdByName());
        assertNull(detail.note().reviewedByName());
        var lines = detail.products().getFirst().lots();
        var keptLine = lines.stream().filter(line -> line.item() == kept).findFirst().orElseThrow();
        var goneLine = lines.stream().filter(line -> line.item() == goneLot).findFirst().orElseThrow();
        assertEquals("LOT-CFAE4B9C-DDF", keptLine.lotCode());
        assertNull(goneLine.lotCode());
        assertEquals("Bơ lạt Anchor", goneLine.productName());
    }

    @Test
    void listLoadsNamesForTheWholePageInOneQuery() {
        UUID staffId = UUID.randomUUID();
        StocktakeNote first = note(staffId);
        StocktakeNote second = note(null);
        when(notes.findVisible(anyBoolean(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 20), 2));
        when(users.findAllById(List.of(staffId, managerId)))
                .thenReturn(List.of(user(staffId, "Nguyễn Văn A"), user(managerId, "Trần Thị B")));

        List<StocktakeNoteResponse> page = service.list(null, null, PageRequest.of(0, 20)).getContent();

        assertEquals("Nguyễn Văn A", page.get(0).handleByName());
        assertNull(page.get(1).handleByName());
        assertEquals("Trần Thị B", page.get(1).createdByName());
        verify(users, times(1)).findAllById(any());
    }

    @Test
    void jsonKeepsEntityFieldsAtTopLevelAndAddsNames() {
        StocktakeNote note = note(null);
        StocktakeItem line = item(note, UUID.randomUUID(), UUID.randomUUID());
        line.setActualQuantity(new BigDecimal("8"));
        line.setDamagedQuantity(BigDecimal.ONE);
        when(users.findAllById(List.of(managerId))).thenReturn(List.of(user(managerId, "Trần Thị B")));
        when(notes.findById(note.getNoteId())).thenReturn(Optional.of(note));
        when(items.findByNoteIdOrderByItemId(note.getNoteId())).thenReturn(List.of(line));

        JsonNode json = new JsonMapper().valueToTree(service.get(note.getNoteId()));

        JsonNode noteJson = json.get("note");
        assertEquals(note.getNoteId().toString(), noteJson.get("noteId").asString());
        assertEquals(note.getCode(), noteJson.get("code").asString());
        assertEquals("DRAFT", noteJson.get("status").asString());
        assertTrue(noteJson.has("createdAt"));
        assertEquals("Trần Thị B", noteJson.get("createdByName").asString());
        assertTrue(noteJson.get("handleByName").isNull());
        assertFalse(noteJson.has("note"));
        JsonNode lotJson = json.get("products").get(0).get("lots").get(0);
        assertEquals(line.getItemId().toString(), lotJson.get("itemId").asString());
        assertEquals(0, new BigDecimal("7").compareTo(lotJson.get("goodQuantity").decimalValue()));
        assertTrue(lotJson.has("lotCode"));
        assertTrue(lotJson.has("productName"));
        assertFalse(lotJson.has("item"));
    }

    private StocktakeNote note(UUID handleBy) {
        StocktakeNote note = new StocktakeNote();
        note.setNoteId(UUID.randomUUID());
        note.setCode("STK-" + note.getNoteId());
        note.setCreatedBy(managerId);
        note.setHandleBy(handleBy);
        return note;
    }

    private static StocktakeItem item(StocktakeNote note, UUID productId, UUID lotId) {
        StocktakeItem item = new StocktakeItem();
        item.setItemId(UUID.randomUUID());
        item.setNoteId(note.getNoteId());
        item.setProductId(productId);
        item.setLotId(lotId);
        item.setSystemQuantity(BigDecimal.TEN);
        item.setUnitCost(BigDecimal.ONE);
        return item;
    }

    private static User staff(String fullName, String email, String phone) {
        User user = user(UUID.randomUUID(), fullName);
        user.setRole(Role.STAFF);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmail(email);
        user.setPhone(phone);
        return user;
    }

    private static User user(UUID userId, String fullName) {
        User user = new User();
        user.setUserId(userId);
        user.setFullName(fullName);
        return user;
    }
}
