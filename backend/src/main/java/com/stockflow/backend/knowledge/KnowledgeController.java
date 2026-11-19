package com.stockflow.backend.knowledge;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {
    private final KnowledgeService service;

    public KnowledgeController(KnowledgeService service) { this.service = service; }

    @PostMapping("/reindex")
    public KnowledgeService.IndexResult reindex(@RequestParam(defaultValue = "false") boolean force) {
        return service.reindex(force);
    }

    @PostMapping("/search")
    public KnowledgeService.SearchResult search(@Valid @RequestBody SearchQuery query) {
        return service.search(query.query());
    }

    public record SearchQuery(@NotBlank @Size(max = 500) String query) {}
}
