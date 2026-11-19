package com.stockflow.backend.knowledge;

import org.flywaydb.core.Flyway;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KnowledgeProperties.class)
public class KnowledgeConfiguration {
    // Not a DataSource bean: business JPA/Flyway keep their original connection.
    @Bean
    @Lazy
    KnowledgeDatabase knowledgeDatabase(KnowledgeProperties properties) {
        if (!properties.enabled()) throw new IllegalStateException("Knowledge retrieval is disabled");
        if (properties.dimensions() != 1024) throw new IllegalStateException("Knowledge schema requires 1024 dimensions");
        var source = new DriverManagerDataSource(properties.jdbcUrl(), properties.username(), properties.password());
        Flyway.configure().dataSource(source).locations("classpath:db/knowledge").load().migrate();
        return new KnowledgeDatabase(new JdbcTemplate(source),
                new TransactionTemplate(new DataSourceTransactionManager(source)));
    }

    @Bean
    @Lazy
    PgVectorStore knowledgeVectorStore(KnowledgeDatabase database, EmbeddingModel embedding,
                                       KnowledgeProperties properties) {
        return PgVectorStore.builder(database.jdbc(), embedding)
                .dimensions(properties.dimensions()).vectorTableName("knowledge_vectors")
                .initializeSchema(false).build();
    }

    public record KnowledgeDatabase(JdbcTemplate jdbc, TransactionTemplate transactions) {}
}
