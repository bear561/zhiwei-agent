package com.zhiwei.agent.eval;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RAG 检索召回评测（2026-12-29，需真实 DashScope embedding Key，设置 RUN_AGENT_EVAL=true 才执行）：
 * 对 10 条典型问题做裸向量检索（topK=4），检查命中文档文本是否包含期望关键词，统计 recall@4 并写报告
 * backend/target/agent-rag-eval-report.txt。执行前需先 POST /agent/rag/ingest 灌入最新文档。
 * 普通 mvn test / CI 默认跳过（不产生 embedding 费用）。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_AGENT_EVAL", matches = "true")
class AgentRagEvalTest {

    private record EvalCase(String query, List<String> expectedKeywords) {
    }

    @Resource
    private VectorStore vectorStore;

    @Test
    void recallAt4_onGoldenQueries() {
        Map<String, List<String>> cases = new LinkedHashMap<>();
        cases.put("订单状态3是什么意思", List.of("已核销"));
        cases.put("秒杀券每个人限购几张", List.of("一人一单", "限购"));
        cases.put("下单后多久没支付会自动取消", List.of("10 分钟", "自动取消"));
        cases.put("AI 助手秒杀提议多久有效", List.of("5 分钟", "提议"));
        cases.put("连续签到天数怎么计算", List.of("连续签到", "签到"));
        cases.put("海底捞火锅店", List.of("海底捞"));
        cases.put("老北京铜锅涮羊肉", List.of("铜锅", "涮肉", "涮羊肉"));
        cases.put("港式茶餐厅", List.of("茶餐厅"));
        cases.put("适合约会的浪漫餐厅", List.of("浪漫", "约会"));
        cases.put("拍照好看的餐厅", List.of("拍照", "好看"));
        int pass = 0;
        List<String> report = new ArrayList<>();
        report.add("=== 知味 RAG 召回评测 " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + " ===");
        for (Map.Entry<String, List<String>> entry : cases.entrySet()) {
            List<Document> docs = vectorStore.similaritySearch(
                    SearchRequest.builder().query(entry.getKey()).topK(4).build());
            String joined = docs.stream().map(d -> d.getText() == null ? "" : d.getText()).collect(Collectors.joining("\n"));
            boolean hit = entry.getValue().stream().anyMatch(joined::contains);
            if (hit) {
                pass++;
            }
            String topIds = docs.stream().map(d -> d.getId() + "(" + (d.getScore() == null ? "-" : String.format("%.3f", d.getScore())) + ")")
                    .collect(Collectors.joining(", "));
            report.add((hit ? "PASS" : "FAIL") + " | " + entry.getKey() + " | expect " + entry.getValue() + " | top: " + topIds);
        }
        int total = cases.size();
        report.add("");
        report.add("recall@4=" + pass + "/" + total + " (" + Math.round(pass * 100.0 / total) + "%)");
        try {
            Files.createDirectories(Path.of("target"));
            Files.writeString(Path.of("target/agent-rag-eval-report.txt"), String.join("\n", report));
        } catch (Exception ignored) {
        }
        report.forEach(System.out::println);
        assertTrue(pass >= 7, "RAG 召回率应不低于 7/10，实际 " + pass + "/" + total);
    }
}
