package org.td.message.ffmpeg.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;
/**
 * 线程池配置
 */
@Configuration
public class ThreadPoolConfig {

    @Bean("frameProcessingPool")
    public ThreadPoolTaskExecutor frameProcessingExecutor(FFmpegConfig config) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(config.getProcessingThreads());
        executor.setMaxPoolSize(config.getProcessingThreads() * 2);
        executor.setQueueCapacity(config.getFrameQueueSize());
        executor.setThreadNamePrefix("frame-processor-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
