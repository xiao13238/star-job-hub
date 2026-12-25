package com.starjob.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Dify 应用配置：仅辅助功能，不参与审核决策、不直接写库
 */
@Data
@Component
@ConfigurationProperties(prefix = "dify")
public class DifyProperties {

    /** Dify 应用 API 地址 */
    private String baseUrl;

    /** 各应用 API Key：safety-assistant / polish-assistant / recommend-assistant */
    private Map<String, String> apiKeys;

    /** 调用超时毫秒 */
    private long timeoutMs = 5000;
}
