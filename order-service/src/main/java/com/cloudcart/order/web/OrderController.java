package com.cloudcart.order.web;

import com.cloudcart.order.dto.OrderResponse;
import com.cloudcart.order.dto.PlaceOrderRequest;
import com.cloudcart.order.service.OrderService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse place(@RequestHeader("X-User-Id") Long userId,
                               @Valid @RequestBody PlaceOrderRequest request) {
        return service.place(userId, request);
    }

    @GetMapping
    public List<OrderResponse> mine(@RequestHeader("X-User-Id") Long userId) {
        return service.listForUser(userId);
    }

    @GetMapping("/{id}")
    public OrderResponse get(@RequestHeader("X-User-Id") Long userId,
                             @RequestHeader(value = "X-User-Role", defaultValue = "USER") String role,
                             @PathVariable Long id) {
        return service.get(id, userId, "ADMIN".equals(role));
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(@RequestHeader("X-User-Id") Long userId,
                                @RequestHeader(value = "X-User-Role", defaultValue = "USER") String role,
                                @PathVariable Long id) {
        return service.cancel(id, userId, "ADMIN".equals(role));
    }
}
