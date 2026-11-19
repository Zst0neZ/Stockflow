package com.stockflow.backend.knowledge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.model.ollama.autoconfigure.OllamaApiAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaEmbeddingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.*;

// Explicit opt-in; connects only to the separate knowledge DB, never the inventory DB or DeepSeek.
@EnabledIfEnvironmentVariable(named = "RAG_INTEGRATION", matches = "true")
class KnowledgeIntegrationTest {
    @Test
    void realOllamaEmbeddingsCanBeImportedAndSearched() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OllamaApiAutoConfiguration.class, OllamaEmbeddingAutoConfiguration.class))
                .withUserConfiguration(KnowledgeConfiguration.class, KnowledgeDocumentLoader.class, KnowledgeService.class)
                .withPropertyValues("spring.ai.model.chat=deepseek", "spring.ai.model.embedding=ollama",
                        "spring.ai.ollama.embedding.model=bge-m3", "spring.ai.ollama.embedding.truncate=false",
                        "spring.ai.ollama.init.pull-model-strategy=never", "stockflow.knowledge.enabled=true",
                        "stockflow.knowledge.jdbc-url=jdbc:postgresql://localhost:5433/stockflow_knowledge?connectTimeout=5&socketTimeout=120",
                        "stockflow.knowledge.username=" + required("RAG_TEST_USER"),
                        "stockflow.knowledge.password=" + required("RAG_TEST_PASSWORD"),
                        "stockflow.knowledge.dimensions=1024", "stockflow.knowledge.top-k=4",
                        "stockflow.knowledge.similarity-threshold=0.45")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertEquals(1024, context.getBean(org.springframework.ai.embedding.EmbeddingModel.class).embed("库存盘点").length);
                    var service = context.getBean(KnowledgeService.class);
                    var indexed = service.reindex(false);
                    assertTrue(indexed.status().equals("INDEXED") || indexed.status().equals("UNCHANGED"));
                    assertEquals(66, indexed.chunks());
                    assertEquals("UNCHANGED", service.reindex(false).status());
                    var result = service.search("账面100，实际盘点97，盘点数量应填写多少？");
                    assertEquals("FOUND", result.status());
                    assertTrue(result.passages().stream().anyMatch(passage -> passage.ruleId().equals("KB-COUNT-001")
                            || passage.ruleId().equals("KB-FAQ-001")));
                    assertTrue(result.passages().stream().noneMatch(passage -> passage.source().startsWith("09-") || passage.source().startsWith("10-")));
                    // Fail after the DELETE to prove the original index survives an interrupted replacement.
                    var failingStore = org.mockito.Mockito.mock(org.springframework.ai.vectorstore.pgvector.PgVectorStore.class);
                    org.mockito.Mockito.doThrow(new IllegalStateException("simulated embedding failure"))
                            .when(failingStore).add(org.mockito.ArgumentMatchers.anyList());
                    var beans = new org.springframework.beans.factory.support.StaticListableBeanFactory();
                    beans.addBean("db", context.getBean(KnowledgeConfiguration.KnowledgeDatabase.class));
                    beans.addBean("store", failingStore);
                    var failingService = new KnowledgeService(context.getBean(KnowledgeProperties.class),
                            context.getBean(KnowledgeDocumentLoader.class),
                            beans.getBeanProvider(KnowledgeConfiguration.KnowledgeDatabase.class),
                            beans.getBeanProvider(org.springframework.ai.vectorstore.pgvector.PgVectorStore.class), "bge-m3");
                    assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> failingService.reindex(true));
                    assertEquals("FOUND", service.search("盘点数量怎么填？").status());
                });
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing test connection setting");
        return value;
    }
}
