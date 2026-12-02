package com.cloudcart.gateway;

import io.jsonwebtoken.Claims;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Authenticates every request routed to a backend service.
 *
 * <ul>
 *   <li>Public routes (login/register, browsing products) pass through without a token.</li>
 *   <li>Everything else needs a valid {@code Authorization: Bearer <jwt>} header.</li>
 *   <li>Client-supplied {@code X-User-*} headers are always stripped, then re-added from the verified token,
 *       so a caller can never impersonate another user or claim the ADMIN role.</li>
 * </ul>
 */
@Component
public class AuthenticationFilter implements GlobalFilter, Ordered {

    static final String USER_ID = "X-User-Id";
    static final String USER_EMAIL = "X-User-Email";
    static final String USER_ROLE = "X-User-Role";

    private static final AntPathMatcher MATCHER = new AntPathMatcher();
    private static final List<String> PUBLIC_ANY_METHOD = List.of("/api/auth/**");
    private static final List<String> PUBLIC_GET = List.of("/api/products", "/api/products/**");

    private final JwtValidator jwt;

    public AuthenticationFilter(JwtValidator jwt) {
        this.jwt = jwt;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        ServerHttpRequest.Builder cleaned = request.mutate().headers(h -> {
            h.remove(USER_ID);
            h.remove(USER_EMAIL);
            h.remove(USER_ROLE);
        });

        Optional<Claims> claims = bearerToken(request).flatMap(jwt::validate);
        if (claims.isPresent()) {
            Claims c = claims.get();
            cleaned.headers(h -> {
                h.set(USER_ID, c.getSubject());
                h.set(USER_EMAIL, String.valueOf(c.get("email")));
                h.set(USER_ROLE, String.valueOf(c.get("role")));
            });
            return chain.filter(exchange.mutate().request(cleaned.build()).build());
        }

        if (isPublic(request.getMethod(), path)) {
            return chain.filter(exchange.mutate().request(cleaned.build()).build());
        }

        String message = bearerToken(request).isPresent() ? "Invalid or expired token" : "Authentication required";
        return reject(exchange.getResponse(), message);
    }

    static boolean isPublic(HttpMethod method, String path) {
        if (!path.startsWith("/api/")) {
            return true; // static storefront files, actuator health
        }
        if (PUBLIC_ANY_METHOD.stream().anyMatch(p -> MATCHER.match(p, path))) {
            return true;
        }
        return HttpMethod.GET.equals(method) && PUBLIC_GET.stream().anyMatch(p -> MATCHER.match(p, path));
    }

    private static Optional<String> bearerToken(ServerHttpRequest request) {
        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7) && header.length() > 7) {
            return Optional.of(header.substring(7).trim());
        }
        return Optional.empty();
    }

    private static Mono<Void> reject(ServerHttpResponse response, String message) {
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        String body = "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"%s\"}"
                .formatted(message);
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100; // before routing filters
    }
}
