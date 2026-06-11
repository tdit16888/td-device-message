package org.td.message.config;

import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse配置类
 * @since : 2025-08-26
 */
//@Configuration
//@EnableAsync
public class SseConfig implements AsyncConfigurer {

    //@Bean
    public Executor asyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(50);
        executor.setMaxPoolSize(200);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("SSE-Executor-");
        executor.initialize();
        return executor;
    }

    //@Override
    public Executor getAsyncExecutor() {
        return asyncExecutor();
    }

}
