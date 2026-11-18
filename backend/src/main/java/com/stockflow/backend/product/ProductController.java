package com.stockflow.backend.product;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import com.stockflow.backend.common.PageResponse;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService service;
    public ProductController(ProductService service) { this.service = service; }

    @GetMapping
    public PageResponse<ProductResponse> list(@RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) Boolean enabled,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        return service.list(keyword, enabled, page, size);
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody ProductRequest request) { return service.create(request); }
    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable long id, @Valid @RequestBody ProductRequest request) {
        return service.update(id, request);
    }
    @PatchMapping("/{id}/status")
    public ProductResponse setStatus(@PathVariable long id, @Valid @RequestBody ProductStatusRequest request) {
        return service.setEnabled(id, request.enabled());
    }
}
