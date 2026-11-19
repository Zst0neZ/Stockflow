package com.stockflow.backend.knowledge;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("stockflow.knowledge")
public record KnowledgeProperties(boolean enabled, String jdbcUrl, String username, String password,
                                  int dimensions, int topK, double similarityThreshold) {}
