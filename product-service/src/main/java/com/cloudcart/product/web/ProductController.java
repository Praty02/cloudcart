package com.cloudcart.product.web;

import com.cloudcart.product.dto.PageResponse;
import com.cloudcart.product.dto.ProductRequest;
import com.cloudcart.product.dto.ProductResponse;
import com.cloudcart.product.service.ProductService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private static final Set<String> SORTABLE = Set.of("name", "price", "createdAt", "stock");

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ProductResponse> list(@RequestParam(required = false) String q,
                                              @RequestParam(required = false) String category,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "12") int size,
                                              @RequestParam(defaultValue = "name") String sort,
                                              @RequestParam(defaultValue = "asc") String dir) {
        if (!SORTABLE.contains(sort)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "sort must be one of " + SORTABLE);
        }
        Sort.Direction direction = "desc".equalsIgnoreCase(dir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sort));
        return service.search(q, category, pageable);
    }

    @GetMapping("/categories")
    public List<String> categories() {
        return service.categories();
    }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@RequestHeader(value = "X-User-Role", required = false) String role,
                                  @Valid @RequestBody ProductRequest request) {
        requireAdmin(role);
        return service.create(request);
    }

    @PutMapping("/{id}")
    public ProductResponse update(@RequestHeader(value = "X-User-Role", required = false) String role,
                                  @PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        requireAdmin(role);
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader(value = "X-User-Role", required = false) String role, @PathVariable Long id) {
        requireAdmin(role);
        service.delete(id);
    }

    private static void requireAdmin(String role) {
        if (role == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        if (!"ADMIN".equals(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
        }
    }
}
