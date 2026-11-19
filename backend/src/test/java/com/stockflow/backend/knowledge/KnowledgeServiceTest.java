package com.stockflow.backend.knowledge;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgeServiceTest {
    @Test
    void disabledAndInvalidQueriesNeverConnectToDatabase() {
        var beans = new StaticListableBeanFactory();
        var loader = mock(KnowledgeDocumentLoader.class);
        var service = service(false, loader, beans);
        assertEquals("DISABLED", service.search("盘点怎么填").status());
        assertEquals("INVALID_QUERY", service.search(" ").status());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> service.reindex(false));
        verifyNoInteractions(loader);
    }

    @Test
    void staleIndexIsNotUsedForAnswers() throws Exception {
        var beans = new StaticListableBeanFactory();
        var jdbc = mock(JdbcTemplate.class);
        beans.addBean("db", new KnowledgeConfiguration.KnowledgeDatabase(jdbc, null));
        var store = mock(PgVectorStore.class);
        beans.addBean("store", store);
        var loader = mock(KnowledgeDocumentLoader.class);
        when(loader.load("bge-m3", 1024)).thenReturn(new KnowledgeDocumentLoader.Corpus(List.of(), "new-revision"));
        when(jdbc.queryForList("SELECT revision FROM knowledge_index_state WHERE id = 1", String.class)).thenReturn(List.of("old-revision"));
        assertEquals("NOT_INDEXED", service(true, loader, beans).search("盘点怎么填").status());
        verifyNoInteractions(store);
    }

    @Test
    void connectionFailureDoesNotLeakDetails() {
        var service = service(true, new KnowledgeDocumentLoader(), new StaticListableBeanFactory());
        var result = service.search("盘点怎么填");
        assertEquals("UNAVAILABLE", result.status());
        assertTrue(result.passages().isEmpty());
        assertFalse(result.message().contains("Bean"));
    }

    private static KnowledgeService service(boolean enabled, KnowledgeDocumentLoader loader, StaticListableBeanFactory beans) {
        return new KnowledgeService(new KnowledgeProperties(enabled, "unused", "unused", "unused", 1024, 4, 0.45),
                loader, beans.getBeanProvider(KnowledgeConfiguration.KnowledgeDatabase.class), beans.getBeanProvider(PgVectorStore.class), "bge-m3");
    }
}
