package com.cloudcart.product.web;

import com.cloudcart.product.dto.ReservationResponse;
import com.cloudcart.product.dto.StockRequest;
import com.cloudcart.product.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service endpoints used by order-service. The gateway only routes {@code /api/**},
 * so these are not reachable from the internet; in Kubernetes a NetworkPolicy restricts them further.
 */
@RestController
@RequestMapping("/internal/stock")
public class InternalStockController {

    private final ProductService service;

    public InternalStockController(ProductService service) {
        this.service = service;
    }

    @PostMapping("/reserve")
    public ReservationResponse reserve(@Valid @RequestBody StockRequest request) {
        return service.reserve(request);
    }

    @PostMapping("/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@Valid @RequestBody StockRequest request) {
        service.release(request);
    }
}
