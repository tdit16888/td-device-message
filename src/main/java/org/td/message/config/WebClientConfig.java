package org.td.message.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : webClient配置类
 * @since : 2025-05-13
 */
@Configuration
public class WebClientConfig {

    @Value("${webclient.service1.url}")
    private String service1Url;

    @Value("${webclient.service2.url}")
    private String service2Url;

    @Value("${webclient.service3.url}")
    private String service3Url;

    private WebClient buildWebClient(String baseUrl) {
        return WebClient.builder()
            .baseUrl(baseUrl)
            .defaultHeader("User-Agent", "MyApp/1.0")
            .build();
    }

    @Bean(name = "webClient")
    public WebClient webClient() {
        return buildWebClient(service1Url);
    }

    @Bean(name = "webClientFace")
    public WebClient webClientFace() {
        return buildWebClient(service2Url);
    }

    @Bean(name = "webClientGoal")
    public WebClient webClientGoal() {
        return buildWebClient(service3Url);
    }
}
