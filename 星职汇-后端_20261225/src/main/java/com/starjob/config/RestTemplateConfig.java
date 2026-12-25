package com.starjob.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * RestTemplate：用于后端调用 Dify 应用 API
 */
@Configuration
public class RestTemplateConfig {

    @Bean
    public RestTemplate restTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        // 工作流阻塞模式需等待大模型生成，读超时放宽到 30 秒
        factory.setReadTimeout(30000);
        return new RestTemplate(factory);
    }
}
