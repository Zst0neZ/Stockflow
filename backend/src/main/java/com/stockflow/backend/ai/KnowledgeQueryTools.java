package com.stockflow.backend.ai;

import com.stockflow.backend.knowledge.KnowledgeService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;

public class KnowledgeQueryTools {
    private final KnowledgeService knowledge;
    private final List<KnowledgeService.SearchResult> results = new ArrayList<>();

    public KnowledgeQueryTools(KnowledgeService knowledge) { this.knowledge = knowledge; }

    @Tool(description = "检索StockFlow业务知识：术语、出入库规则、盘点、低库存、权限及异常处理。只读，不能获取实时库存或执行操作。")
    public KnowledgeService.SearchResult searchBusinessKnowledge(
            @ToolParam(description = "明确的业务规则问题，1到500字符；结合必要上下文，不包含无关私人信息") String query) {
        var result = knowledge.search(query);
        results.add(result);
        return result;
    }

    public String references() {
        var sources = results.stream().flatMap(result -> result.passages().stream())
                .map(passage -> passage.source() + " / " + passage.ruleId()).distinct().toList();
        if (!sources.isEmpty()) return "\n\n本轮检索资料：\n" + String.join("\n", sources);
        return results.isEmpty() ? "" : "\n\n本轮知识检索未获得可用依据，请核实相关规则。";
    }
}
