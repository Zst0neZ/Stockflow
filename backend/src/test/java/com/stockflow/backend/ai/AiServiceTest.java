package com.stockflow.backend.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AiServiceTest {
    @Test
    void businessQuestionRetrievesKnowledgeAndAppendsActualSources() {
        var knowledge = mock(com.stockflow.backend.knowledge.KnowledgeService.class);
        when(knowledge.search("盘点数量怎么填")).thenReturn(new com.stockflow.backend.knowledge.KnowledgeService.SearchResult(
                "FOUND", "参考资料", List.of(new com.stockflow.backend.knowledge.KnowledgeService.Passage(
                "04-盘点与差异处理.md", "KB-COUNT-001", "盘点填最终实际数量"))));
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var call = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall(
                "knowledge", "function", "searchBusinessKnowledge", "{\"query\":\"盘点数量怎么填\"}"))).build();
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(call))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("应填最终实盘数量。")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var result = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, new AiConversationStore(),
                mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), knowledge)
                .chat(7L, null, "盘点数量怎么填");
        assertTrue(result.reply().contains("最终实盘数量"));
        assertTrue(result.reply().contains("04-盘点与差异处理.md / KB-COUNT-001"));
        verify(knowledge).search("盘点数量怎么填");
        verifyNoInteractions(inventory);
    }

    @Test
    void followUpUsesUserHistoryAndQueriesInventoryAgain() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var lookup = new com.stockflow.backend.inventory.SkuInventoryResult("SKU-1", "NOT_FOUND", "未找到",
                new com.stockflow.backend.common.PageResponse<>(List.of(), 0, 20, 0, 0), java.time.Instant.now());
        when(inventory.lookupSku("SKU-1", 0)).thenReturn(lookup);
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var call = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall(
                "lookup", "function", "queryInventoryBySku", "{\"sku\":\"SKU-1\",\"page\":0}"))).build();
        when(model.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(call))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("SKU-1 未找到")))),
                new ChatResponse(List.of(new Generation(call))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("重新查询后仍未找到")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, new AiConversationStore(), mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var first = service.chat(7L, null, "查询SKU-1库存");
        var followUp = service.chat(7L, first.conversationId(), "再查一次");
        assertEquals(first.conversationId(), followUp.conversationId());
        assertEquals(List.of(lookup), followUp.inventoryLookups());
        verify(inventory, times(2)).lookupSku("SKU-1", 0);
        var prompts = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(4)).call(prompts.capture());
        var followUpPrompt = prompts.getAllValues().get(2).getInstructions();
        assertTrue(followUpPrompt.stream().anyMatch(item -> item instanceof org.springframework.ai.chat.messages.UserMessage
                && item.getText().equals("查询SKU-1库存")));
        assertEquals("再查一次", prompts.getAllValues().get(2).getUserMessages().getLast().getText());
    }

    @Test
    void assistantTextCannotAuthorizeSkuAndFailedTurnsAreNotSaved() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var call = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall(
                "lookup", "function", "queryInventoryBySku", "{\"sku\":\"INVENTED\",\"page\":0}"))).build();
        when(model.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage("示例SKU为INVENTED")))))
                .thenThrow(new IllegalStateException("failed"))
                .thenReturn(new ChatResponse(List.of(new Generation(call))),
                        new ChatResponse(List.of(new Generation(new AssistantMessage("请提供SKU")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var store = new AiConversationStore();
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, store, mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var first = service.chat(7L, null, "给个示例");
        assertThrows(ResponseStatusException.class, () -> service.chat(7L, first.conversationId(), "失败的问题"));
        var result = service.chat(7L, first.conversationId(), "查询该商品");
        assertEquals("INVALID_SKU", result.inventoryLookups().getFirst().status());
        verifyNoInteractions(inventory);
        var session = store.acquire(7L, first.conversationId());
        assertEquals(4, session.history().size());
        assertTrue(session.history().stream().noneMatch(item -> item.getText().equals("失败的问题")));
        store.release(session);
    }

    @Test
    void guessedSkuIsRejectedWithoutCallingBusinessService() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var tools = new InventoryQueryTools(inventory, "请查询电脑库存");
        assertEquals("INVALID_SKU", tools.queryInventoryBySku("GUESSED-SKU", 0).status());
        verifyNoInteractions(inventory);
    }

    @Test
    void toolPreservesDatabaseQuantitiesAndPagination() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var row = new com.stockflow.backend.inventory.InventoryResponse(1L, "SKU-1", "电脑", "台",
                1L, "MEL-01", "墨尔本仓", new java.math.BigDecimal("12.500"),
                java.math.BigDecimal.TEN, false, null);
        var lookup = new com.stockflow.backend.inventory.SkuInventoryResult("SKU-1", "FOUND", "查询成功",
                new com.stockflow.backend.common.PageResponse<>(List.of(row), 0, 20, 1, 1), java.time.Instant.now());
        when(inventory.lookupSku("SKU-1", 0)).thenReturn(lookup);
        var tools = new InventoryQueryTools(inventory, "查询SKU-1的库存");
        assertEquals(lookup, tools.queryInventoryBySku("SKU-1", 0));
        assertEquals(new java.math.BigDecimal("12.500"), tools.results().getFirst().inventory().content().getFirst().quantity());
    }

    @Test
    void modelToolCallQueriesServiceAndReturnsSourceData() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var lookup = new com.stockflow.backend.inventory.SkuInventoryResult("SKU-1", "NOT_FOUND", "未找到该SKU",
                new com.stockflow.backend.common.PageResponse<>(List.of(), 0, 20, 0, 0), java.time.Instant.now());
        when(inventory.lookupSku("SKU-1", 0)).thenReturn(lookup);
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var toolMessage = AssistantMessage.builder().toolCalls(List.of(
                new AssistantMessage.ToolCall("call-1", "function", "queryInventoryBySku", "{\"sku\":\"SKU-1\",\"page\":0}"))).build();
        when(model.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(toolMessage))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("未找到 SKU-1，请检查编码。")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, new AiConversationStore(), mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var result = service.chat(1L, null, "查询 SKU-1 的库存");
        assertEquals(List.of(lookup), result.inventoryLookups());
        assertTrue(result.reply().contains("未找到"));
        verify(inventory).lookupSku("SKU-1", 0);
        verify(model, times(2)).call(any(Prompt.class));
        assertTrue(service.chat(1L, null, "什么是安全库存？").inventoryLookups().isEmpty());
    }

    @Test
    void modelCanOnlyProposeDraftAndRepeatedToolCallsDoNotDuplicateIt() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var drafts = mock(com.stockflow.backend.inventory.InventoryDraftService.class);
        var draft = new com.stockflow.backend.inventory.InventoryDraftService.Draft(List.of(), List.of("请核对仓库"));
        when(drafts.resolve(anyList())).thenReturn(draft);
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var call = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall(
                "draft", "function", "proposeInventoryOperations",
                "{\"operations\":[{\"sku\":\"SKU-1\",\"warehouseCode\":\"MEL-01\",\"type\":\"STOCK_IN\",\"quantity\":20,\"reason\":\"AI辅助库存操作\",\"note\":null}]}"))).build();
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(call))),
                new ChatResponse(List.of(new Generation(call))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("已成功入库20台。")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, new AiConversationStore(), drafts, mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var result = service.chat(7L, null, "SKU-1 MEL-01入库20台");
        assertEquals(draft, result.inventoryDraft());
        assertTrue(result.reply().contains("未执行库存操作"));
        assertTrue(result.reply().contains("请核对仓库"));
        assertTrue(result.reply().contains("可以使用名称或编码"));
        assertFalse(result.reply().contains("已成功入库"));
        verify(drafts, times(1)).resolve(anyList());
        verifyNoInteractions(inventory);
    }

    @Test
    void naturalWordingAndContextualFollowUpCanProposeWithoutRepeatingCodes() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var drafts = mock(com.stockflow.backend.inventory.InventoryDraftService.class);
        when(drafts.resolve(anyList())).thenReturn(new com.stockflow.backend.inventory.InventoryDraftService.Draft(List.of(), List.of()));
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        String arguments = """
                {"operations":[{"sku":"DEMO-KEYBOARD","warehouseCode":"墨尔本中心仓库",
                "type":"STOCK_IN","quantity":20,"reason":"采购到货","note":null}]}
                """;
        var firstCall = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall("first", "function", "proposeInventoryOperations", arguments))).build();
        var followUpCall = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall("next", "function", "proposeInventoryOperations", arguments.replace(":20", ":30")))).build();
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(firstCall))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("请核对草稿")))),
                new ChatResponse(List.of(new Generation(followUpCall))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("新建议已生成，请删除旧草稿后核对")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, new AiConversationStore(), drafts, mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var first = service.chat(7L, null, "给墨尔本中心仓库入库DEMO-KEYBOARD20个原因是采购到货");
        service.chat(7L, first.conversationId(), "改成30个");
        var batches = org.mockito.ArgumentCaptor.<List<com.stockflow.backend.inventory.InventoryDraftService.Candidate>>captor();
        verify(drafts, times(2)).resolve(batches.capture());
        assertEquals("DEMO-KEYBOARD", batches.getAllValues().getFirst().getFirst().sku());
        assertEquals("墨尔本中心仓库", batches.getAllValues().getFirst().getFirst().warehouseCode());
        assertEquals(new java.math.BigDecimal("30"), batches.getAllValues().getLast().getFirst().quantity());
        verifyNoInteractions(inventory);
    }

    @Test
    void keywordToolSupportsNaturalQuestionAndKeepsFiltersOnNextPage() {
        var inventory = mock(com.stockflow.backend.inventory.InventoryService.class);
        var result = new com.stockflow.backend.inventory.InventorySearchResult("27寸 显示器", "墨尔本中心仓库", "FOUND", "找到商品",
                new com.stockflow.backend.common.PageResponse<>(List.of(), 0, 20, 21, 2), List.of(), java.time.Instant.now());
        when(inventory.searchInventory(eq("27寸 显示器"), eq("墨尔本中心仓库"), eq(false), anyInt())).thenReturn(result);
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        String args = "{\"keyword\":\"27寸 显示器\",\"warehouseReference\":\"墨尔本中心仓库\",\"lowStock\":false,\"page\":0}";
        var firstCall = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall("search", "function", "searchInventory", args))).build();
        var nextCall = AssistantMessage.builder().toolCalls(List.of(new AssistantMessage.ToolCall("next", "function", "searchInventory", args.replace(":0", ":1")))).build();
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(firstCall))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("查询到显示器")))),
                new ChatResponse(List.of(new Generation(nextCall))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("查询到下一页")))));
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), inventory, new AiConversationStore(),
                mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var first = service.chat(7L, null, "墨尔本中心仓库，都有什么27寸显示器");
        assertEquals(List.of(result), first.inventorySearches());
        assertTrue(first.inventoryLookups().isEmpty());
        var next = service.chat(7L, first.conversationId(), "下一页");
        assertEquals(List.of(result), next.inventorySearches());
        verify(inventory).searchInventory("27寸 显示器", "墨尔本中心仓库", false, 0);
        verify(inventory).searchInventory("27寸 显示器", "墨尔本中心仓库", false, 1);
        verifyNoMoreInteractions(inventory);
    }

    @Test
    void quotaIsCheckedBeforeAllocatingConversationOrCallingModel() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        var limiter = mock(AiRateLimiter.class);
        var conversations = mock(AiConversationStore.class);
        doThrow(new AiRateLimiter.LimitExceeded(10, 100, 30)).when(limiter).consume(7L);
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), mock(com.stockflow.backend.inventory.InventoryService.class),
                conversations, mock(com.stockflow.backend.inventory.InventoryDraftService.class), limiter, mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var exception = assertThrows(ResponseStatusException.class, () -> service.chat(7L, null, "查询库存"));
        assertEquals(429, exception.getStatusCode().value());
        verify(limiter).consume(7L);
        verifyNoInteractions(conversations);
        verify(model, never()).call(any(Prompt.class));
    }

    private AiService service(ChatModel model) {
        when(model.getOptions()).thenReturn(org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build());
        var beans = new StaticListableBeanFactory();
        beans.addBean("builder", ChatClient.builder(model));
        return new AiService(beans.getBeanProvider(ChatClient.Builder.class), mock(com.stockflow.backend.inventory.InventoryService.class), new AiConversationStore(), mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
    }

    @Test
    void returnsModelAnswerAndIncludesBusinessBoundary() {
        ChatModel model = mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            assertTrue(prompt.getSystemMessage().getText().contains("不得编造"));
            assertEquals("什么是安全库存？", prompt.getUserMessage().getText());
            return new ChatResponse(List.of(new Generation(new AssistantMessage("用于防范缺货的库存。"))));
        });
        assertEquals("用于防范缺货的库存。", service(model).chat(1L, null, " 什么是安全库存？ ").reply());
        verify(model).call(any(Prompt.class));
    }

    @Test
    void upstreamFailureDoesNotExposeDetails() {
        ChatModel model = mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenThrow(new IllegalStateException("sensitive-upstream-body"));
        var exception = assertThrows(ResponseStatusException.class, () -> service(model).chat(1L, null, "你好"));
        assertEquals(502, exception.getStatusCode().value());
        assertFalse(exception.getReason().contains("sensitive-upstream-body"));
        assertNull(exception.getCause());
    }

    @Test
    void emptyAnswerReturnsBadGateway() {
        ChatModel model = mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage(" ")))));
        var exception = assertThrows(ResponseStatusException.class, () -> service(model).chat(1L, null, "你好"));
        assertEquals(502, exception.getStatusCode().value());
    }

    @Test
    void disabledAiReturnsServiceUnavailable() {
        var beans = new StaticListableBeanFactory();
        var service = new AiService(beans.getBeanProvider(ChatClient.Builder.class), mock(com.stockflow.backend.inventory.InventoryService.class), new AiConversationStore(), mock(com.stockflow.backend.inventory.InventoryDraftService.class), mock(AiRateLimiter.class), mock(com.stockflow.backend.knowledge.KnowledgeService.class));
        var exception = assertThrows(ResponseStatusException.class, () -> service.chat(1L, null, "你好"));
        assertEquals(503, exception.getStatusCode().value());
    }
}
