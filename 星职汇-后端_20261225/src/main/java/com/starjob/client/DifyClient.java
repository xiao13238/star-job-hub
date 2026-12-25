package com.starjob.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starjob.config.DifyProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dify 调用客户端。
 * 边界：Dify 负责安全问答、岗位描述润色，以及在 Java 规则召回的候选岗位范围内
 * 做语义重排与推荐理由生成；不做硬过滤、不决定审核结果、不直接修改数据库。
 * 调用失败时降级（返回 null 或兜底文案），保证报名 / 审核 / 推荐主流程不受影响。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DifyClient {

    private final DifyProperties difyProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 场景 -> 对应 Dify 应用 Key 配置项 */
    private static final String KEY_SAFETY = "safety-assistant";
    private static final String KEY_POLISH = "polish-assistant";
    private static final String KEY_RECOMMEND = "recommend-assistant";
    private static final String KEY_RANK = "recommend-rank";

    private static final String SAFETY_FALLBACK =
            "安全小助手暂时不可用，请先核实岗位信息，切勿缴纳押金或泄露证件银行卡信息。";

    /** AI 重排选中的岗位：jobId + 个性化推荐理由 */
    public static class AiPick {
        public final Long jobId;
        public final String reason;

        public AiPick(Long jobId, String reason) {
            this.jobId = jobId;
            this.reason = reason;
        }
    }

    /** 1. 安全问答：调用「校园兼职」工作流 /workflows/run */
    public String safetyAnswer(String query, String user) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("inputs", Map.of("query", query));
            body.put("response_mode", "blocking");
            body.put("user", user);
            JsonNode node = postWorkflow(KEY_SAFETY, body);
            String answer = extractAnswer(node);
            return answer == null || answer.isBlank() ? SAFETY_FALLBACK : answer;
        } catch (Exception e) {
            log.warn("Dify 安全问答降级：{}", e.getMessage());
            return SAFETY_FALLBACK;
        }
    }

    /** 2. 岗位描述润色：仅整理表达，不允许新增薪资/福利/工作内容 */
    public String polishDescription(String rawDescription) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("inputs", Map.of("raw_description", rawDescription));
            body.put("response_mode", "blocking");
            body.put("user", "enterprise");
            JsonNode node = postCompletion(KEY_POLISH, body);
            return extractAnswer(node);
        } catch (Exception e) {
            log.warn("Dify 岗位润色降级：{}", e.getMessage());
            return rawDescription;
        }
    }

    /** 3. 推荐理由生成：Spring Boot 已完成筛选排序，Dify 只把匹配点改写成一句通俗理由 */
    public String recommendReason(String studentSummary, String jobSummary) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("inputs", Map.of(
                    "student_summary", studentSummary,
                    "job_summary", jobSummary));
            body.put("response_mode", "blocking");
            body.put("user", "student");
            JsonNode node = postCompletion(KEY_RECOMMEND, body);
            return extractAnswer(node);
        } catch (Exception e) {
            log.warn("Dify 推荐理由降级：{}", e.getMessage());
            return "与你的求职意向较为匹配，建议查看详情。";
        }
    }

    /**
     * 4. 智能体批量重排：输入学生画像 + 规则召回的候选岗位 JSON，
     * 期望工作流输出 {"picks":[{"job_id":7,"reason":"..."}]}（也兼容数组 / recommendations 等结构）。
     * 未配置 Key、调用失败或结果无法解析时返回 null，由 JobService 降级为规则排序。
     */
    public List<AiPick> recommendRank(String studentSummary, String jobsJson) {
        if (!usableKey(KEY_RANK)) {
            return null;
        }
        try {
            Map<String, Object> inputs = new HashMap<>();
            inputs.put("student_summary", studentSummary);
            inputs.put("jobs_json", jobsJson);

            Map<String, Object> body = new HashMap<>();
            body.put("inputs", inputs);
            body.put("response_mode", "blocking");
            body.put("user", "student");

            JsonNode node = postWorkflow(KEY_RANK, body);
            return parsePicks(extractAnswer(node));
        } catch (Exception e) {
            log.warn("Dify 智能重排降级：{}", e.getMessage());
            return null;
        }
    }

    // ---------------- 结果解析 ----------------

    private List<AiPick> parsePicks(String answer) {
        if (answer == null || answer.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(stripCodeFence(answer.trim()));
            JsonNode arr = null;
            if (root.isArray()) {
                arr = root;
            } else {
                for (String field : new String[]{"picks", "recommendations", "items", "jobs", "data"}) {
                    JsonNode candidate = root.get(field);
                    if (candidate != null && candidate.isArray()) {
                        arr = candidate;
                        break;
                    }
                }
            }
            if (arr == null) {
                return null;
            }

            List<AiPick> picks = new ArrayList<>();
            for (JsonNode item : arr) {
                JsonNode idNode = firstNonNull(
                        item.get("job_id"), item.get("jobId"), item.get("id"));
                if (idNode == null || idNode.isNull()) {
                    continue;
                }
                long jobId;
                try {
                    jobId = idNode.asLong();
                } catch (Exception ex) {
                    continue;
                }
                if (jobId <= 0) {
                    continue;
                }
                JsonNode reasonNode = firstNonNull(
                        item.get("reason"),
                        item.get("recommend_reason"),
                        item.get("recommendReason"),
                        item.get("comment"));
                String reason = reasonNode == null ? "" : reasonNode.asText("").trim();
                picks.add(new AiPick(jobId, reason));
            }
            return picks.isEmpty() ? null : picks;
        } catch (Exception e) {
            log.warn("Dify 重排结果 JSON 解析失败：{}", e.getMessage());
            return null;
        }
    }

    private String stripCodeFence(String text) {
        if (text.startsWith("```")) {
            int firstNewLine = text.indexOf('\n');
            if (firstNewLine >= 0) {
                text = text.substring(firstNewLine + 1);
            }
            int fenceEnd = text.lastIndexOf("```");
            if (fenceEnd >= 0) {
                text = text.substring(0, fenceEnd);
            }
        }
        return text.trim();
    }

    private JsonNode firstNonNull(JsonNode... nodes) {
        for (JsonNode node : nodes) {
            if (node != null && !node.isNull()) {
                return node;
            }
        }
        return null;
    }

    private boolean usableKey(String scene) {
        String key = difyProperties.getApiKeys() == null
                ? null : difyProperties.getApiKeys().get(scene);
        // 空 Key 或 yml 中的 xxxx 占位 Key 不发起无效请求
        return key != null && !key.isBlank() && !key.contains("xxxx");
    }

    // ---------------- 内部调用 ----------------

    private JsonNode postWorkflow(String keyScene, Map<String, Object> body) throws Exception {
        String key = difyProperties.getApiKeys().get(keyScene);
        String url = difyProperties.getBaseUrl() + "/workflows/run";
        return doPost(url, key, body);
    }

    private JsonNode postCompletion(String keyScene, Map<String, Object> body) throws Exception {
        String key = difyProperties.getApiKeys().get(keyScene);
        String url = difyProperties.getBaseUrl() + "/completion-messages";
        return doPost(url, key, body);
    }

    private JsonNode doPost(String url, String apiKey, Map<String, Object> body) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        String resp = restTemplate.postForObject(url, entity, String.class);
        return objectMapper.readTree(resp);
    }

    private String extractAnswer(JsonNode node) {
        if (node == null) {
            return "";
        }
        // chat/completion 返回 answer；workflow 返回 data.outputs.answer / text
        if (node.has("answer") && !node.get("answer").isNull()) {
            return node.get("answer").asText();
        }
        if (node.has("data") && node.get("data").has("outputs")) {
            JsonNode outputs = node.get("data").get("outputs");
            if (outputs.has("answer")) {
                return outputs.get("answer").asText();
            }
            if (outputs.has("text")) {
                return outputs.get("text").asText();
            }
        }
        return "";
    }
}
