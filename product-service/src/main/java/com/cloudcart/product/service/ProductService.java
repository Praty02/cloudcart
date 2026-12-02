package com.cloudcart.product.service;

import com.cloudcart.product.domain.Product;
import com.cloudcart.product.dto.PageResponse;
import com.cloudcart.product.dto.ProductRequest;
import com.cloudcart.product.dto.ProductResponse;
import com.cloudcart.product.dto.ReservationResponse;
import com.cloudcart.product.dto.ReservationResponse.ReservedItem;
import com.cloudcart.product.dto.StockRequest;
import com.cloudcart.product.repository.ProductRepository;
import com.cloudcart.product.web.ApiException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository products;

    public ProductService(ProductRepository products) {
        this.products = products;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> search(String query, String category, Pageable pageable) {
        boolean hasQuery = query != null && !query.isBlank();
        boolean hasCategory = category != null && !category.isBlank();
        Page<Product> page;
        if (hasQuery && hasCategory) {
            page = products.findByNameContainingIgnoreCaseAndCategoryIgnoreCase(query.trim(), category.trim(), pageable);
        } else if (hasQuery) {
            page = products.findByNameContainingIgnoreCase(query.trim(), pageable);
        } else if (hasCategory) {
            page = products.findByCategoryIgnoreCase(category.trim(), pageable);
        } else {
            page = products.findAll(pageable);
        }
        return PageResponse.from(page, ProductResponse::from);
    }

    @Transactional(readOnly = true)
    public ProductResponse get(Long id) {
        return ProductResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<String> categories() {
        return products.findCategories();
    }

    @Transactional
    public ProductResponse create(ProductRequest r) {
        Product saved = products.save(new Product(r.name(), r.description(), r.category(), r.price(), r.stock(),
                r.imageUrl()));
        return ProductResponse.from(saved);
    }

    @Transactional
    public ProductResponse update(Long id, ProductRequest r) {
        Product p = find(id);
        p.setName(r.name());
        p.setDescription(r.description());
        p.setCategory(r.category());
        p.setPrice(r.price());
        p.setStock(r.stock());
        p.setImageUrl(r.imageUrl());
        return ProductResponse.from(p);
    }

    @Transactional
    public void delete(Long id) {
        products.delete(find(id));
    }

    /**
     * Atomically reserves stock for every item, or none of them (single transaction).
     * Quantities for the same product are merged, and rows are processed in id order to avoid deadlocks.
     */
    @Transactional
    public ReservationResponse reserve(StockRequest request) {
        List<ReservedItem> reserved = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : merge(request).entrySet()) {
            Product p = find(e.getKey());
            try {
                p.decreaseStock(e.getValue());
            } catch (IllegalStateException ex) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Only " + p.getStock() + " left in stock for '" + p.getName() + "'");
            }
            reserved.add(new ReservedItem(p.getId(), p.getName(), p.getPrice(), e.getValue()));
        }
        reserved.sort(Comparator.comparing(ReservedItem::productId));
        return new ReservationResponse(reserved);
    }

    /** Returns stock, e.g. when an order is cancelled or could not be saved. */
    @Transactional
    public void release(StockRequest request) {
        merge(request).forEach((id, qty) -> products.findById(id).ifPresent(p -> p.increaseStock(qty)));
    }

    private Map<Long, Integer> merge(StockRequest request) {
        Map<Long, Integer> merged = new TreeMap<>();
        request.items().forEach(i -> merged.merge(i.productId(), i.quantity(), Integer::sum));
        return merged;
    }

    private Product find(Long id) {
        return products.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Product " + id + " not found"));
    }
}
