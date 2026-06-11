package org.td.message.ffmpeg.exception;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.config.ReconnectConfig;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.service.TdCameraTaskService;
import org.td.message.webclient.domain.SseConnection;

import java.util.concurrent.Callable;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : ffmpeg重连实现
 * @since : 2025-08-28
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ReconnectStrategy {

    private final ReconnectConfig config;
    private final MeterRegistry meterRegistry;
    private final TdCameraTaskService cameraTaskService;

    /**
     * 执行带退避策略的重连
     * <p>无限重试，直到重连成功或会话被停止</p>
     */
    public void executeWithRetry(SseConnection sseConnection, Callable<Boolean> action) {
        if (!config.isEnabled()) {
            return;
        }

        int attempt = 0;
        long delay = config.getInitialDelay();
        String sessionId = sseConnection != null ? sseConnection.getClientId() : "unknown";

        while (true) {
            try {
                attempt++;
                log.info("[{}] 尝试重新连接会话，第{}次尝试", sessionId, attempt);

                Boolean success = action.call();
                if (Boolean.TRUE.equals(success)) {
                    log.info("[{}] 成功重新连接会话", sessionId);
                    meterRegistry.counter("ffmpeg.reconnect.success").increment();
                    return;
                }

                log.warn("[{}] 重新连接尝试 {} 返回失败状态", sessionId, attempt);
                meterRegistry.counter("ffmpeg.reconnect.failed").increment();

                // 等待一段时间后重试
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.warn("[{}] 重新连接被中断", sessionId);
                    return;
                }

                // 增加下一次的等待时间（指数退避）
                delay = (long) Math.min(delay * config.getBackoffMultiplier(), config.getMaxDelay());

            } catch (Exception e) {
                log.warn("[{}] 重新连接尝试 {} 失败: {}", sessionId, attempt, e.getMessage());
                meterRegistry.counter("ffmpeg.reconnect.failed").increment();

                // 等待一段时间后重试
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.warn("[{}] 重新连接被中断", sessionId);
                    return;
                }

                // 增加下一次的等待时间（指数退避）
                delay = (long) Math.min(delay * config.getBackoffMultiplier(), config.getMaxDelay());
            }
        }
    }

    public void stopTask(SseConnection connection){
        TdCameraTask cameraTask = new TdCameraTask();
        cameraTask.setCameraTaskId(connection.getTaskId());
        cameraTask.setTaskStatus(0);
        cameraTaskService.updateById(cameraTask);
    }
}
