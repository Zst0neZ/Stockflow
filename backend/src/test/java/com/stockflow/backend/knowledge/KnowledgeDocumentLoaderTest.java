package com.stockflow.backend.knowledge;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class KnowledgeDocumentLoaderTest {
    private final KnowledgeDocumentLoader loader = new KnowledgeDocumentLoader();

    @Test
    void packagedCorpusExcludesEvaluationAndPreservesWholeRules() throws Exception {
        var corpus = loader.load("bge-m3", 1024);
        assertEquals(66, corpus.documents().size());
        assertEquals(8, corpus.documents().stream().map(document -> document.getMetadata().get("source")).distinct().count());
        assertTrue(corpus.documents().stream().noneMatch(document -> document.getText().contains("E01 |")));
        var counting = corpus.documents().stream().filter(document -> document.getMetadata().get("ruleId").equals("KB-COUNT-005")).findFirst().orElseThrow();
        assertTrue(counting.getText().contains("旧盘点会被拒绝"));
        assertTrue(counting.getText().contains("使用同一编号和相同内容重试会返回原流水"));
        assertEquals(corpus.revision(), loader.load("bge-m3", 1024).revision());
    }

    @Test
    void contentChangesInvalidateRevisionAndModelChangesInvalidateDocumentIds() throws Exception {
        var before = loader.load(new Resource[]{resource("01.md", "旧规则", true)}, "bge-m3", 1024);
        var after = loader.load(new Resource[]{resource("01.md", "新规则", true)}, "bge-m3", 1024);
        assertNotEquals(before.revision(), after.revision());
        assertNotEquals(before.documents().getFirst().getId(), after.documents().getFirst().getId());
        var changedModel = loader.load(new Resource[]{resource("01.md", "旧规则", true)}, "another", 1024);
        assertNotEquals(before.revision(), changedModel.revision());
    }

    @Test
    void ignoresOptOutDocumentsAndRejectsDuplicateRules() throws Exception {
        var corpus = loader.load(new Resource[]{resource("01.md", "实际规则", true), resource("09.md", "考试答案", false)}, "bge-m3", 1024);
        assertEquals(1, corpus.documents().size());
        assertFalse(corpus.documents().getFirst().getText().contains("考试答案"));
        assertThrows(IOException.class, () -> loader.load(new Resource[]{resource("01.md", "a", true), resource("02.md", "b", true)}, "bge-m3", 1024));
    }

    private static Resource resource(String name, String body, boolean ingest) {
        String text = "---\ntitle: 测试\nupdated_at: 2026-11-19\nrag_ingest: " + ingest
                + "\n---\n# 文档\n## KB-TEST-001：规则【现行规则】\n" + body;
        return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8)) {
            @Override public String getFilename() { return name; }
        };
    }
}
