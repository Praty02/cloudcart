package com.cloudcart.order.service;

import com.cloudcart.order.client.ProductClient;
import com.cloudcart.order.client.Reservation;
import com.cloudcart.order.client.StockItem;
import com.cloudcart.order.domain.Order;
import com.cloudcart.order.domain.OrderItem;
import com.cloudcart.order.dto.OrderResponse;
import com.cloudcart.order.dto.PlaceOrderRequest;
import com.cloudcart.order.repository.OrderRepository;
import com.cloudcart.order.web.ApiException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places and cancels orders. Stock lives in product-service, so placing an order is a small saga:
 * reserve stock remotely, then save the order locally; if saving fails, a compensating call releases the stock.
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final ProductClient products;
    private final Counter placedCounter;
    private final Counter cancelledCounter;

    public OrderService(OrderRepository orders, ProductClient products, MeterRegistry metrics) {
        this.orders = orders;
        this.products = products;
        this.placedCounter = Counter.builder("cloudcart.orders.placed").description("Orders placed").register(metrics);
        this.cancelledCounter = Counter.builder("cloudcart.orders.cancelled").description("Orders cancelled")
                .register(metrics);
    }

    public OrderResponse place(Long userId, PlaceOrderRequest request) {
        List<StockItem> stock = request.items().stream()
                .map(i -> new StockItem(i.productId(), i.quantity()))
                .toList();
        Reservation reservation = products.reserve(stock);
        try {
            Order order = new Order(userId, request.shippingAddress());
            reservation.items().forEach(r ->
                    order.addItem(new OrderItem(r.productId(), r.name(), r.unitPrice(), r.quantity())));
            Order saved = orders.save(order);
            placedCounter.increment();
            log.info("Order {} placed by user {} total {}", saved.getId(), userId, saved.getTotal());
            return OrderResponse.from(saved);
        } catch (RuntimeException e) {
            log.error("Saving order failed, releasing reserved stock", e);
            products.release(stock); // compensating action
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> listForUser(Long userId) {
        return orders.findByUserIdOrderByCreatedAtDesc(userId).stream().map(OrderResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse get(Long id, Long userId, boolean admin) {
        return OrderResponse.from(findOwned(id, userId, admin));
    }

    @Transactional
    public OrderResponse cancel(Long id, Long userId, boolean admin) {
        Order order = findOwned(id, userId, admin);
        try {
            order.cancel();
        } catch (IllegalStateException e) {
            throw new ApiException(HttpStatus.CONFLICT, e.getMessage());
        }
        products.release(order.getItems().stream()
                .map(i -> new StockItem(i.getProductId(), i.getQuantity()))
                .toList());
        cancelledCounter.increment();
        return OrderResponse.from(order);
    }

    private Order findOwned(Long id, Long userId, boolean admin) {
        Order order = orders.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order " + id + " not found"));
        if (!admin && !order.getUserId().equals(userId)) {
            // 404 rather than 403, so users can't probe which order ids exist
            throw new ApiException(HttpStatus.NOT_FOUND, "Order " + id + " not found");
        }
        return order;
    }
}
