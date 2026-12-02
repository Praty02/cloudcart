package com.cloudcart.order;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cloudcart.order.client.ProductClient;
import com.cloudcart.order.client.Reservation;
import com.cloudcart.order.client.Reservation.ReservedItem;
import com.cloudcart.order.client.StockItem;
import com.cloudcart.order.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class OrderApiTest {

    private static final String ORDER = """
            {"items": [{"productId": 1, "quantity": 2}, {"productId": 5, "quantity": 1}],
             "shippingAddress": "CGC Landran, Mohali, Punjab"}
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @MockBean
    private ProductClient productClient;

    private long placeOrder(long userId) throws Exception {
        when(productClient.reserve(anyList())).thenReturn(new Reservation(List.of(
                new ReservedItem(1L, "Mechanical Keyboard", new BigDecimal("3499.00"), 2),
                new ReservedItem(5L, "Clean Code", new BigDecimal("549.00"), 1))));
        String body = mvc.perform(post("/api/orders").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.total").value(7547.00))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    @Test
    void placeOrderComputesTotalFromReservedPrices() throws Exception {
        long id = placeOrder(10L);
        mvc.perform(get("/api/orders/" + id).header("X-User-Id", 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].lineTotal").value(6998.00));
        mvc.perform(get("/api/orders").header("X-User-Id", 10))
                .andExpect(jsonPath("$[0].id").value(id));
    }

    @Test
    void usersCannotSeeOtherUsersOrdersButAdminsCan() throws Exception {
        long id = placeOrder(20L);
        mvc.perform(get("/api/orders/" + id).header("X-User-Id", 21)).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/" + id).header("X-User-Id", 99).header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk());
    }

    @Test
    void cancelReleasesStockOnlyOnce() throws Exception {
        long id = placeOrder(30L);
        mvc.perform(post("/api/orders/" + id + "/cancel").header("X-User-Id", 30))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        verify(productClient).release(List.of(new StockItem(1L, 2), new StockItem(5L, 1)));
        mvc.perform(post("/api/orders/" + id + "/cancel").header("X-User-Id", 30))
                .andExpect(status().isConflict());
    }

    @Test
    void outOfStockIsPassedThroughAndNothingIsSaved() throws Exception {
        when(productClient.reserve(anyList()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "Only 1 left in stock for 'Clean Code'"));
        mvc.perform(post("/api/orders").header("X-User-Id", 40).contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only 1 left in stock for 'Clean Code'"));
        mvc.perform(get("/api/orders").header("X-User-Id", 40)).andExpect(jsonPath("$.length()").value(0));
        verify(productClient, never()).release(anyList());
    }

    @Test
    void requestsAreValidatedAndRequireIdentity() throws Exception {
        mvc.perform(post("/api/orders").header("X-User-Id", 50).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"productId\": 1, \"quantity\": 0}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/orders").header("X-User-Id", 50).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": []}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
    }
}
