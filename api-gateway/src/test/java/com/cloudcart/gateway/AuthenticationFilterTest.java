package com.cloudcart.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class AuthenticationFilterTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-123";
    private static final SecretKey KEY = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    private final AuthenticationFilter filter = new AuthenticationFilter(new JwtValidator(SECRET, "cloudcart"));

    private static String token(String role, Instant expiry, SecretKey key) {
        return Jwts.builder().issuer("cloudcart").subject("42").claim("email", "a@b.com").claim("role", role)
                .issuedAt(Date.from(Instant.now())).expiration(Date.from(expiry)).signWith(key).compact();
    }

    /** Runs the filter and returns the request forwarded downstream (null if the filter rejected it). */
    private ServerHttpRequest run(MockServerWebExchange exchange) {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            forwarded.set(ex.getRequest());
            return Mono.empty();
        };
        filter.filter(exchange, chain).block();
        return forwarded.get();
    }

    @Test
    void validTokenAddsIdentityHeaders() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER", Instant.now().plusSeconds(60), KEY)));
        ServerHttpRequest forwarded = run(exchange);
        assertThat(forwarded).isNotNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Id")).isEqualTo("42");
        assertThat(forwarded.getHeaders().getFirst("X-User-Role")).isEqualTo("USER");
    }

    @Test
    void spoofedIdentityHeadersAreRemoved() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/products")
                .header("X-User-Role", "ADMIN").header("X-User-Id", "1"));
        ServerHttpRequest forwarded = run(exchange);
        assertThat(forwarded).isNotNull(); // public route
        assertThat(forwarded.getHeaders().containsKey("X-User-Role")).isFalse();
        assertThat(forwarded.getHeaders().containsKey("X-User-Id")).isFalse();
    }

    @Test
    void protectedRouteWithoutTokenIsRejected() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders"));
        assertThat(run(exchange)).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void expiredOrForgedTokensAreRejected() {
        SecretKey otherKey = Keys.hmacShaKeyFor("another-secret-another-secret-12345".getBytes(StandardCharsets.UTF_8));
        for (String t : new String[] {
                token("ADMIN", Instant.now().minusSeconds(5), KEY),
                token("ADMIN", Instant.now().plusSeconds(60), otherKey),
                "not.a.jwt"}) {
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/orders")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + t));
            assertThat(run(exchange)).isNull();
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    void publicRouteRules() {
        assertThat(AuthenticationFilter.isPublic(HttpMethod.POST, "/api/auth/login")).isTrue();
        assertThat(AuthenticationFilter.isPublic(HttpMethod.GET, "/api/products/3")).isTrue();
        assertThat(AuthenticationFilter.isPublic(HttpMethod.POST, "/api/products")).isFalse();
        assertThat(AuthenticationFilter.isPublic(HttpMethod.GET, "/api/orders")).isFalse();
        assertThat(AuthenticationFilter.isPublic(HttpMethod.GET, "/index.html")).isTrue();
    }
}
