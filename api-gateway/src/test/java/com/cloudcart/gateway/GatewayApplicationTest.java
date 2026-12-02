package com.cloudcart.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayApplicationTest {

    @Autowired
    private WebTestClient web;

    @Test
    void servesStorefrontAndHealth() {
        web.get().uri("/index.html").exchange().expectStatus().isOk();
        web.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }

    @Test
    void protectedApiNeedsToken() {
        web.get().uri("/api/orders").exchange().expectStatus().isUnauthorized();
    }
}
