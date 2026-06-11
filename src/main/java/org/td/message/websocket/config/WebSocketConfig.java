package org.td.message.websocket.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServerEndpointExporter;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;
import org.td.message.websocket.handler.WebSocketServer;
import org.td.message.websocket.manager.WebSocketClientManager;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : websocket配置类
 * @since : 2025-06-25
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // 可选的服务器端处理
        registry.addHandler(myHandler(), "/ws").setAllowedOrigins("*");
    }

    @Bean
    public WebSocketServer myHandler() {
        return new WebSocketServer();
    }

    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        // 设置最大消息大小
        container.setMaxTextMessageBufferSize(2048 * 2048 * 100);
        container.setMaxBinaryMessageBufferSize(2048 * 2048 * 100);
        //开启消息压缩
        container.setAsyncSendTimeout(60000L);
        return container;
    }


    @Bean(name = "webSocketTaskExecutor")
    public ThreadPoolTaskExecutor webSocketExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(20);
        executor.setQueueCapacity(30);
        executor.setThreadNamePrefix("WebSocket-Executor-");
        executor.initialize();
        return executor;
    }

    @Bean
    public ServerEndpointExporter serverEndpointExporter() {
        return new ServerEndpointExporter();
    }

    @Bean
    public WebSocketClientManager webSocketClientManager() {
        return new WebSocketClientManager();
    }
}
