package com.cloudcart.order.client;

import com.cloudcart.order.web.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * HTTP client for product-service, protected by a Resilience4j circuit breaker: when product-service
 * is down, calls fail fast with 503 instead of piling up threads waiting for timeouts.
 */
@Component
public class ProductClient {

    private static final Logger log = LoggerFactory.getLogger(ProductClient.class);

    private final RestClient http;
    private final ObjectMapper json;

    public ProductClient(RestClient.Builder builder, ObjectMapper json,
                         @Value("${cloudcart.product-service.url}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2_000);
        factory.setReadTimeout(5_000);
        this.http = builder.baseUrl(baseUrl).requestFactory(factory).build();
        this.json = json;
    }

    @CircuitBreaker(name = "productService", fallbackMethod = "reserveFallback")
    public Reservation reserve(List<StockItem> items) {
        return http.post()
                .uri("/internal/stock/reserve")
                .body(Map.of("items", items))
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                    // business errors (out of stock, unknown product) are passed through to the caller
                    throw new ApiException(HttpStatus.valueOf(res.getStatusCode().value()),
                            detail(res.getBody().readAllBytes()));
                })
                .body(Reservation.class);
    }

    @CircuitBreaker(name = "productService")
    public void release(List<StockItem> items) {
        http.post()
                .uri("/internal/stock/release")
                .body(Map.of("items", items))
                .retrieve()
                .toBodilessEntity();
    }

    @SuppressWarnings("unused") // invoked by Resilience4j
    private Reservation reserveFallback(List<StockItem> items, Throwable error) {
        if (error instanceof ApiException api) {
            throw api;
        }
        log.warn("product-service unavailable: {}", error.toString());
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "Inventory service is temporarily unavailable. Please try again shortly.");
    }

    private String detail(byte[] body) {
        try {
            JsonNode node = json.readTree(body);
            return node.hasNonNull("detail") ? node.get("detail").asText() : "Stock reservation failed";
        } catch (java.io.IOException | RestClientException e) {
            return "Stock reservation failed";
        }
    }
}
