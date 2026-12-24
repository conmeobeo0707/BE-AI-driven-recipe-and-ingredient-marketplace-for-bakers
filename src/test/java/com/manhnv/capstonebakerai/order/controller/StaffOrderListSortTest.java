package com.manhnv.capstonebakerai.order.controller;

import com.manhnv.capstonebakerai.common.exception.GlobalExceptionHandler;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /api/v1/staff/orders} sorts by createdAt in the direction {@code sort} names, newest first by default. */
class StaffOrderListSortTest {

    private OrderService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(OrderService.class);
        when(service.getAllForStaff(any(), any(), any())).thenAnswer(call -> new PageImpl<>(List.of(), call.<Pageable>getArgument(2), 0));
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new StaffOrderController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    private Sort.Order createdAtOrder() {
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(service).getAllForStaff(any(), any(), pageable.capture());
        return pageable.getValue().getSort().getOrderFor("createdAt");
    }

    // UTCID01
    @Test
    void getAll_noSort_shouldKeepNewestFirst() throws Exception {
        mvc.perform(get("/api/v1/staff/orders")).andExpect(status().isOk());

        assertThat(createdAtOrder().getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    // UTCID02
    @Test
    void getAll_sortCreatedAtAsc_shouldReturnOldestFirst() throws Exception {
        mvc.perform(get("/api/v1/staff/orders")
                        .param("status", "PENDING").param("page", "0").param("size", "5")
                        .param("sort", "createdAt,asc"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(service).getAllForStaff(eq(OrderStatus.PENDING), isNull(), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    // UTCID03
    @Test
    void getAll_sortCreatedAtDesc_shouldReturnNewestFirst() throws Exception {
        mvc.perform(get("/api/v1/staff/orders").param("sort", "createdAt,desc")).andExpect(status().isOk());

        assertThat(createdAtOrder().getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    // UTCID04
    @Test
    void getAll_unsupportedSort_shouldReturnMalformedRequest() throws Exception {
        for (String sort : new String[]{"totalAmount,asc", "createdAt", "createdAt,up", "createdAt,asc;drop"}) {
            mvc.perform(get("/api/v1/staff/orders").param("sort", sort))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        }
        verifyNoInteractions(service);
    }
}
