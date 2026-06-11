package org.td.message.webclient.sse.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.td.message.ffmpeg.config.FFmpegExecutor;
import org.td.message.ffmpeg.exception.FrameExtractionSession;
import org.td.message.ffmpeg.service.VideoFrameService;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.service.TdCameraTaskService;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.sse.service.SseClientService;
import org.td.message.webclient.sse.service.SseStreamWatchdogService;
import org.td.message.webclient.service.SseWebClientService;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;


/**
 * SSE 流监控服务实现
 * <p>兜底策略：定时检查帧数据流转，无帧则触发完全重连</p>
 *
 * @author : Zhang Hong Yang
 * @since : 2025-05-09
 */
@Slf4j
@Service
public class SseStreamWatchdogServiceImpl implements SseStreamWatchdogService {

    /**
     * 帧数据空闲超时时间（毫秒）
     * 超过此时间没有帧数据，触发完全重启
     */
    private static final long FRAME_IDLE_TIMEOUT_MS = 2 * 60 * 1000; // 2分钟

    /**
     * 重连冷却时间（毫秒）
     * 防止频繁重连
     */
    private static final long RECONNECT_COOLDOWN_MS = 30 * 1000; // 30秒

    /**
     * 最大连续重连次数
     */
    private static final int MAX_CONSECUTIVE_RESTARTS = 3;

    @Lazy
    @Autowired
    private SseWebClientService sseWebClientService;

    @Lazy
    @Autowired
    private SseClientService sseClientService;

    @Lazy
    @Autowired
    private VideoFrameService videoFrameService;

    @Lazy
    @Autowired
    private FFmpegExecutor ffmpegExecutor;

    @Lazy
    @Autowired
    private TdCameraTaskService tdCameraTaskService;

    /**
     * 正在重连中的连接（防止并发重连）
     */
    private final Set<String> restartingConnections = ConcurrentHashMap.newKeySet();

    /**
     * 连接的最后重连时间（用于冷却控制）
     */
    private final Map<String, Long> lastRestartTime = new ConcurrentHashMap<>();

    /**
     * 连续重连次数
     */
    private final Map<String, Integer> consecutiveRestartCount = new ConcurrentHashMap<>();

    /**
     * 是否启用监控
     */
    private volatile boolean enabled = true;

    /**
     * 定时检查帧数据流转
     * 每 30 秒执行一次
     */
    //@Scheduled(fixedRate = 30000, initialDelay = 60000)
    public void checkFrameStreamHealth() {
        if (!enabled) {
            return;
        }

        Map<String, SseConnection> activeConnections = sseWebClientService.getActiveConnections();
        if (activeConnections.isEmpty()) {
            return;
        }

        log.debug("[Frame-Watchdog] 检查 {} 个活跃连接的帧数据流转", activeConnections.size());

        for (Map.Entry<String, SseConnection> entry : activeConnections.entrySet()) {
            String clientId = entry.getKey();
            SseConnection conn = entry.getValue();

            try {
                checkConnectionFrameFlow(clientId, conn);
            } catch (Exception e) {
                log.error("[Frame-Watchdog] 检查连接异常: {} - {}", clientId, e.getMessage());
            }
        }
    }

    /**
     * 检查单个连接的帧数据流转
     */
    private void checkConnectionFrameFlow(String clientId, SseConnection conn) {
        // 1. 检查任务状态是否为开启
        if (!isTaskRunning(clientId, conn)) {
            log.debug("[Frame-Watchdog] {} 任务未运行，跳过检查", clientId);
            return;
        }

        // 2. 获取 FFmpeg 会话的最后帧时间
        long lastFrameTime = getLastFrameTime(clientId);
        long idleTime = System.currentTimeMillis() - lastFrameTime;

        // 3. 未超时，正常
        if (idleTime < FRAME_IDLE_TIMEOUT_MS) {
            // 重置连续重连计数
            consecutiveRestartCount.remove(clientId);
            return;
        }

        // 4. 正在重连中，跳过
        if (restartingConnections.contains(clientId)) {
            log.debug("[Frame-Watchdog] {} 正在重连中，跳过", clientId);
            return;
        }

        // 5. 检查冷却时间
        Long lastRestart = lastRestartTime.get(clientId);
        if (lastRestart != null && System.currentTimeMillis() - lastRestart < RECONNECT_COOLDOWN_MS) {
            log.debug("[Frame-Watchdog] {} 在冷却期内，跳过", clientId);
            return;
        }

        // 6. 检查连续重连次数
        int restartCount = consecutiveRestartCount.getOrDefault(clientId, 0);
        if (restartCount >= MAX_CONSECUTIVE_RESTARTS) {
            log.error("[Frame-Watchdog] {} 连续重连 {} 次失败，停止重连，等待人工介入",
                clientId, restartCount);
            return;
        }

        // 7. 触发完全重启
        log.warn("[Frame-Watchdog] {} 帧数据空闲 {}ms，触发完全重启（第 {} 次）",
            clientId, idleTime, restartCount + 1);

        doFullRestart(clientId, conn);
    }

    /**
     * 检查任务是否在运行状态
     */
    private boolean isTaskRunning(String clientId, SseConnection conn) {
        try {
            Integer taskId = conn.getTaskId();
            if (taskId == null) {
                // 没有 taskId，默认认为在运行
                return true;
            }

            TdCameraTask task = tdCameraTaskService.getById(taskId);
            if (task == null) {
                return false;
            }

            // 任务状态为 OK(1) 表示开启
            Integer OK = 1;
            return OK.equals(task.getTaskStatus());
        } catch (Exception e) {
            log.warn("[Frame-Watchdog] {} 检查任务状态失败: {}", clientId, e.getMessage());
            // 检查失败，默认认为在运行（保守策略）
            return true;
        }
    }

    /**
     * 获取 FFmpeg 会话的最后帧时间
     */
    private long getLastFrameTime(String clientId) {
        try {
            FrameExtractionSession session = ffmpegExecutor.getSession(clientId);
            if (session == null) {
                // 会话不存在，返回很久以前的时间，触发重连
                return 0;
            }

            // 获取 sentFrameTimestamps 中最新的时间戳
            ConcurrentHashMap<Long, Long> timestamps = session.getSentFrameTimestamps();
            if (timestamps.isEmpty()) {
                // 没有发送过帧，返回会话创建时间
                return System.currentTimeMillis() - FRAME_IDLE_TIMEOUT_MS - 1000;
            }

            // 找到最新的时间戳
            long maxTimestamp = 0;
            for (Long ts : timestamps.values()) {
                if (ts > maxTimestamp) {
                    maxTimestamp = ts;
                }
            }
            return maxTimestamp;

        } catch (Exception e) {
            log.warn("[Frame-Watchdog] {} 获取最后帧时间失败: {}", clientId, e.getMessage());
            return 0;
        }
    }

    /**
     * 执行完全重启
     */
    private void doFullRestart(String clientId, SseConnection conn) {
        // 标记正在重连
        if (!restartingConnections.add(clientId)) {
            return; // 已经在重连中
        }

        try {
            // 记录重连时间
            lastRestartTime.put(clientId, System.currentTimeMillis());
            consecutiveRestartCount.merge(clientId, 1, Integer::sum);

            log.info("[Frame-Watchdog] {} ========== 开始完全重启 ==========", clientId);

            // ========== 第一步：断开 SSE 连接 ==========
            log.info("[Frame-Watchdog] {} 步骤1: 断开 SSE 连接", clientId);
            try {
                sseClientService.disconnectSse(clientId);
                sseClientService.cleanVideoSource(clientId);
            } catch (Exception e) {
                log.warn("[Frame-Watchdog] {} 断开 SSE 失败: {}", clientId, e.getMessage());
            }

            // ========== 第二步：停止 FFmpeg 进程 ==========
            log.info("[Frame-Watchdog] {} 步骤2: 停止 FFmpeg 进程", clientId);
            try {
                videoFrameService.stopFrameExtraction(clientId);
            } catch (Exception e) {
                log.warn("[Frame-Watchdog] {} 停止 FFmpeg 失败: {}", clientId, e.getMessage());
            }

            // ========== 第三步：等待一段时间 ==========
            Thread.sleep(3000);

            // ========== 第四步：重新启动 FFmpeg 进程 ==========
            log.info("[Frame-Watchdog] {} 步骤3: 重新启动 FFmpeg 进程", clientId);
            String newSessionId = videoFrameService.startFrameExtraction(
                conn.getCameraUrl(),
                clientId,
                conn.getTaskType(),
                conn.getTaskChildrenType(),
                conn.getStreamId()
            );

            if (newSessionId == null) {
                log.error("[Frame-Watchdog] {} 重启 FFmpeg 失败", clientId);
                return;
            }

            // ========== 第五步：重新订阅 SSE ==========
            log.info("[Frame-Watchdog] {} 步骤4: 重新订阅 SSE", clientId);
            boolean sseConnected = sseClientService.connectToServiceForReconnect(conn, clientId);
            if (!sseConnected) {
                log.error("[Frame-Watchdog] {} 重新订阅 SSE 失败", clientId);
                return;
            }

            // 重置连续重连计数（成功）
            consecutiveRestartCount.remove(clientId);
            log.info("[Frame-Watchdog] {} ========== 完全重启成功 ==========", clientId);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[Frame-Watchdog] {} 重连被中断", clientId);
        } catch (Exception e) {
            log.error("[Frame-Watchdog] {} 完全重启异常: {}", clientId, e.getMessage(), e);
        } finally {
            restartingConnections.remove(clientId);
        }
    }

    @Override
    public void start() {
        enabled = true;
        log.info("[Frame-Watchdog] 监控已启动");
    }

    @Override
    public void stop() {
        enabled = false;
        log.info("[Frame-Watchdog] 监控已停止");
    }

    @Override
    public void register(String clientId) {
        log.debug("[Frame-Watchdog] 注册监控: {}", clientId);
    }

    @Override
    public void unregister(String clientId) {
        lastRestartTime.remove(clientId);
        consecutiveRestartCount.remove(clientId);
        restartingConnections.remove(clientId);
        log.debug("[Frame-Watchdog] 取消监控: {}", clientId);
    }

    @Override
    public boolean forceFullRestart(String clientId) {
        SseConnection conn = sseWebClientService.getActiveConnectionByClientId(clientId);
        if (conn == null) {
            log.warn("[Frame-Watchdog] 连接不存在: {}", clientId);
            return false;
        }

        doFullRestart(clientId, conn);
        return true;
    }

    @Override
    public Map<String, SseConnection> getActiveConnectionsStatus() {
        return sseWebClientService.getActiveConnections();
    }
}
