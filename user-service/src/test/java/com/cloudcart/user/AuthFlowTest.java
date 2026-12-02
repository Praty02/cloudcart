package com.cloudcart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private MvcResult register(String email, String password) throws Exception {
        String body = """
                {"name": "Test User", "email": "%s", "password": "%s"}
                """.formatted(email, password);
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
    }

    @Test
    void registerThenLoginReturnsJwt() throws Exception {
        MvcResult reg = register("alice@example.com", "Secret@123");
        assertThat(reg.getResponse().getStatus()).isEqualTo(201);
        JsonNode node = json.readTree(reg.getResponse().getContentAsString());
        assertThat(node.get("accessToken").asText().split("\\.")).hasSize(3);
        assertThat(node.get("user").get("role").asText()).isEqualTo("USER");
        assertThat(node.get("user").has("passwordHash")).isFalse();

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ALICE@example.com\", \"password\": \"Secret@123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("alice@example.com"));
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        register("bob@example.com", "Secret@123");
        assertThat(register("bob@example.com", "Another@123").getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void wrongPasswordIsUnauthorized() throws Exception {
        register("carol@example.com", "Secret@123");
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"carol@example.com\", \"password\": \"wrong-pass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void validationErrorsAreReported() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\", \"email\": \"not-an-email\", \"password\": \"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").value(containsString("8-72")));
    }

    @Test
    void meUsesGatewayHeaderAndAdminListIsProtected() throws Exception {
        MvcResult reg = register("dave@example.com", "Secret@123");
        long id = json.readTree(reg.getResponse().getContentAsString()).get("user").get("id").asLong();

        mvc.perform(get("/api/users/me").header("X-User-Id", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("dave@example.com"));
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users").header("X-User-Role", "USER")).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email == 'admin@cloudcart.dev')]").exists());
    }
}
