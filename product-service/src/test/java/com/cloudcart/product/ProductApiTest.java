package com.cloudcart.product;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ProductApiTest {

    private static final String NEW_PRODUCT = """
            {"name": "Test Laptop", "description": "16GB RAM", "category": "TestCat",
             "price": 55000.00, "stock": 3}
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private long createProduct() throws Exception {
        String body = mvc.perform(post("/api/products").header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    @Test
    void seededCatalogIsPaginatedAndSearchable() throws Exception {
        mvc.perform(get("/api/products").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.totalElements").isNumber());
        mvc.perform(get("/api/products").param("q", "keyboard"))
                .andExpect(jsonPath("$.content[0].name").value("Mechanical Keyboard"));
        mvc.perform(get("/api/products").param("category", "books").param("sort", "price").param("dir", "desc"))
                .andExpect(jsonPath("$.content[0].name").value("Designing Data-Intensive Applications"));
        mvc.perform(get("/api/products/categories")).andExpect(jsonPath("$[0]").value("Accessories"));
        mvc.perform(get("/api/products").param("sort", "password")).andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdminsCanModifyTheCatalog() throws Exception {
        mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/products").header("X-User-Role", "USER")
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isForbidden());
        long id = createProduct();
        mvc.perform(delete("/api/products/" + id).header("X-User-Role", "ADMIN")).andExpect(status().isNoContent());
        mvc.perform(get("/api/products/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void invalidProductIsRejected() throws Exception {
        mvc.perform(post("/api/products").header("X-User-Role", "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\", \"category\": \"x\", \"price\": -1, \"stock\": -5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.price").exists())
                .andExpect(jsonPath("$.errors.stock").exists());
    }

    @Test
    void reserveIsAllOrNothingAndReleaseRestoresStock() throws Exception {
        long id = createProduct(); // stock 3

        String tooMany = "{\"items\": [{\"productId\": %d, \"quantity\": 2}, {\"productId\": %d, \"quantity\": 2}]}"
                .formatted(id, id);
        mvc.perform(post("/internal/stock/reserve").contentType(MediaType.APPLICATION_JSON).content(tooMany))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only 3 left in stock for 'Test Laptop'"));

        String two = "{\"items\": [{\"productId\": %d, \"quantity\": 2}]}".formatted(id);
        mvc.perform(post("/internal/stock/reserve").contentType(MediaType.APPLICATION_JSON).content(two))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(55000.00))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
        mvc.perform(get("/api/products/" + id)).andExpect(jsonPath("$.stock").value(1));

        mvc.perform(post("/internal/stock/release").contentType(MediaType.APPLICATION_JSON).content(two))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/products/" + id)).andExpect(jsonPath("$.stock").value(3));
    }

    @Test
    void reservingUnknownProductReturns404() throws Exception {
        mvc.perform(post("/internal/stock/reserve").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"productId\": 999999, \"quantity\": 1}]}"))
                .andExpect(status().isNotFound());
    }
}
