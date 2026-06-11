package org.td.message.ffmpeg.monitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.td.message.ffmpeg.config.FFmpegExecutor;
import org.td.message.ffmpeg.exception.FrameExtractionSession;
import org.td.message.ffmpeg.service.ReconnectCoordinatorService;
import org.td.message.util.RedisUtils;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程监控服务
 * <p>
 * 核心职责：
 * 1. 定时扫描所有活跃会话，检测异常进程
 * 2. 检测异常类型：进程终止、心跳超时、无帧超时、帧计数停滞
 * 3. 自动触发外部重连（无限重连直到成功）
 * 4. 将进程状态同步到 Redis（供外部监控和状态查询）
 * 5. 与内部重连协调，避免重复操作
 * </p>
 *
 * <p>
 * 重连机制说明：
 * - 内部重连：由 Session 主线程触发（进程终止/流断开）
 * - 外部重连：由本服务定时任务触发（进程异常/帧停滞）
 * - 两者通过 Redis 分布式锁协调，避免同时执行
 * </p>
 *
 * <p>
 * 定时任务：
 * - monitorProcesses()：每 10 秒执行一次，扫描所有活跃会话
 * </p>
 */
@Slf4j
@Service
public class ProcessMonitorService {

    // ============================================
    // Redis Key 前缀
    // ============================================
    /** 进程状态存储 key */
    private static final String MONITOR_PREFIX = "ffmpeg:process:monitor:";
    /** 心跳 key */
    private static final String HEARTBEAT_PREFIX = "ffmpeg:process:heartbeat:";

    // ============================================
    // 监控配置
    // ============================================
    /** 心跳超时时间（秒），超过此时间未收到心跳认为进程异常 */
    private static final long HEARTBEAT_TIMEOUT_SEC = 60;
    /** 无帧超时时间（秒），超过此时间未收到帧认为流异常 */
    /** 无帧超时时间（秒），缩短以更快检测冻结 */
    private static final long NO_FRAME_TIMEOUT_SEC = 30;
    /** 重连延迟（秒），两次重连之间的最小间隔 */
    private static final long RECONNECT_DELAY_SEC = 5;
    /** Redis 状态 TTL（分钟） */
    private static final long STATUS_TTL_MIN = 5;

    // ============================================
    // 依赖
    // ============================================
    /** FFmpeg 执行器 */
    private final FFmpegExecutor ffmpegExecutor;
    /** 重连协调服务（Redis 分布式锁） */
    private final ReconnectCoordinatorService reconnectCoordinator;
    /** JSON 序列化器 */
    private final ObjectMapper objectMapper;

    // ============================================
    // 本地缓存（避免频繁访问 Redis）
    // ============================================
    /** 上次重连时间缓存 */
    private final Map<String, Long> lastReconnectTimeMap = new ConcurrentHashMap<>();
    /** 重连计数缓存 */
    private final Map<String, Integer> reconnectCountMap = new ConcurrentHashMap<>();
    /** 上次帧计数缓存（用于检测帧是否增长） */
    private final Map<String, Long> lastFrameCountMap = new ConcurrentHashMap<>();

    // ============================================
    // 构造函数
    // ============================================
    public ProcessMonitorService(@Lazy FFmpegExecutor ffmpegExecutor,
                                  ReconnectCoordinatorService reconnectCoordinator) {
        this.ffmpegExecutor = ffmpegExecutor;
        this.reconnectCoordinator = reconnectCoordinator;
        this.objectMapper = new ObjectMapper();
        log.info("ProcessMonitorService 初始化完成");
    }

    // ============================================
    // 定时监控任务
    // ============================================
    /**
     * 定时监控任务 - 每 10 秒执行一次
     * <p>
     * 执行步骤：
     * 1. 获取所有活跃会话
     * 2. 遍历每个会话，检查异常
     * 3. 如果发现异常，触发外部重连
     * 4. 更新所有会话状态到 Redis
     * </p>
     *
     * <p>
     * 异常检测逻辑：
     * - 进程已终止
     * - 帧计数没有增长 + 无帧超时
     * </p>
     */
    @Scheduled(fixedRate = 10000, initialDelay = 10000)
    public void monitorProcesses() {
        try {
            // 步骤1：获取所有活跃会话
            Set<String> sessionIds = ffmpegExecutor.getActiveSessionIds();
            if (sessionIds.isEmpty()) {
                log.debug("[Monitor] 当前无活跃会话");
                return;
            }

            log.info("[Monitor] 开始检查 {} 个活跃会话", sessionIds.size());

            int anomalyCount = 0;

            // 步骤2：遍历每个会话检查异常
            for (String sessionId : sessionIds) {
                try {
                    // 获取会话
                    FrameExtractionSession session = ffmpegExecutor.getSession(sessionId);
                    if (session == null) {
                        // 会话不存在，清理 Redis 状态
                        cleanupRedisStatus(sessionId);
                        lastFrameCountMap.remove(sessionId);
                        continue;
                    }

                    // 【关键】检查 Session 内部是否正在重连
                    // 如果是，则跳过本次监控，避免与内部重连冲突
                    if (session.isReconnecting()) {
                        log.info("[Monitor] Session {} 内部正在重连，跳过外部监控重连", sessionId);
                        continue;
                    }

                    // 获取进程状态
                    Process process = getProcess(sessionId);
                    boolean processAlive = process != null && process.isAlive();

                    // 获取帧相关指标
                    Long sessionLastFrameTime = getLastFrameTime(session);
                    Long currentFrameCount = getFrameCount(session);
                    Long previousFrameCount = lastFrameCountMap.get(sessionId);

                    boolean isAnomalous = false;
                    String anomalyReason = null;
                    long idleSec = 0;

                    // 异常判定1：进程已终止
                    if (!processAlive) {
                        isAnomalous = true;
                        anomalyReason = "进程已终止";
                    }
                    // 异常判定2：帧计数没有增长
                    else if (previousFrameCount != null && currentFrameCount != null) {
                        long frameDelta = currentFrameCount - previousFrameCount;
                        if (frameDelta == 0) {
                            // 帧计数没有增长，检查 lastFrameTime 判断空闲时长
                            if (sessionLastFrameTime != null) {
                                idleSec = (System.currentTimeMillis() - sessionLastFrameTime) / 1000;
                                if (idleSec > NO_FRAME_TIMEOUT_SEC) {
                                    isAnomalous = true;
                                    anomalyReason = String.format("帧计数无增长且无帧超时(%d秒>%d秒), frameCount=%d",
                                        idleSec, NO_FRAME_TIMEOUT_SEC, currentFrameCount);
                                }
                            } else {
                                // 无法获取 lastFrameTime 但帧计数不变，超过一定时间也判异常
                                isAnomalous = true;
                                anomalyReason = String.format("帧计数无增长且无法获取lastFrameTime, frameCount=%d", currentFrameCount);
                            }
                        }
                        // frameDelta > 0: 帧在增长，正常
                    }

                    // 更新本地帧计数缓存
                    if (currentFrameCount != null) {
                        lastFrameCountMap.put(sessionId, currentFrameCount);
                    }

                    // 如果 lastFrameTime 可获取，计算空闲时长
                    if (sessionLastFrameTime != null && idleSec == 0) {
                        idleSec = (System.currentTimeMillis() - sessionLastFrameTime) / 1000;
                    }

                    log.info("[Monitor] 会话 {} 状态: 进程存活={}, 帧计数={}（上次={}）, 本地空闲={}秒",
                        sessionId, processAlive, currentFrameCount, previousFrameCount, idleSec);

                    // 步骤3：如果发现异常，触发重连
                    if (isAnomalous) {
                        anomalyCount++;
                        log.warn("[Monitor] 检测到异常会话: {}, 原因: {}, 进程存活: {}, 帧计数: {}（上次: {}）, 空闲: {}秒",
                            sessionId, anomalyReason, processAlive, currentFrameCount, previousFrameCount, idleSec);

                        triggerReconnect(sessionId);
                    }

                    // 步骤4：更新状态到 Redis（用于外部监控和状态查询）
                    updateProcessStatus(session, idleSec);

                } catch (Exception e) {
                    log.error("[Monitor] 检查会话 {} 异常: {}", sessionId, e.getMessage());
                }
            }

            if (anomalyCount > 0) {
                log.warn("[Monitor] 本次检查发现 {} 个异常会话", anomalyCount);
            }

        } catch (Exception e) {
            log.error("[Monitor] 监控任务执行异常: {}", e.getMessage(), e);
        }
    }

    // ============================================
    // 外部重连触发
    // ============================================
    /**
     * 触发外部重连
     * <p>
     * 与内部重连协调机制：
     * 1. 检查 Session.isReconnecting() - 本地重连状态
     * 2. 检查 Redis 状态 - 其他实例的重连状态
     * 3. 获取 Redis 分布式锁 - 防止多实例同时重连
     * </p>
     *
     * <p>
     * 执行步骤：
     * 1. 验证会话存在
     * 2. 检查是否正在重连
     * 3. 获取 Redis 分布式锁
     * 4. 更新状态为重连中
     * 5. 异步执行重连
     * 6. 释放锁
     * </p>
     *
     * @param sessionId 会话ID
     */
    public void triggerReconnect(String sessionId) {
        // 步骤1：验证会话存在
        FrameExtractionSession session = ffmpegExecutor.getSession(sessionId);
        if (session == null) {
            log.warn("[Monitor] 会话 {} 不存在，无法重连", sessionId);
            return;
        }

        // 步骤2：检查 Session 内部是否正在重连
        if (session.isReconnecting()) {
            log.warn("[Monitor] 会话 {} 内部正在重连中，跳过外部触发", sessionId);
            return;
        }

        // 步骤3：检查 Redis 中的重连状态
        ProcessMonitorStatus currentStatus = getProcessStatus(sessionId);
        if (currentStatus != null && ProcessMonitorStatus.STATUS_RECONNECTING.equals(currentStatus.getStatus())) {
            log.warn("[Monitor] 会话 {} 正在重连中，跳过", sessionId);
            return;
        }

        // 步骤4：检查重连间隔，避免频繁重连
        Long lastReconnectTime = lastReconnectTimeMap.get(sessionId);
        if (lastReconnectTime != null) {
            long elapsed = System.currentTimeMillis() - lastReconnectTime;
            if (elapsed < RECONNECT_DELAY_SEC * 1000) {
                log.debug("[Monitor] 会话 {} 距离上次重连仅 {}ms，跳过", sessionId, elapsed);
                return;
            }
        }

        // 步骤5：【关键】尝试获取 Redis 分布式锁
        boolean lockAcquired = false;
        try {
            lockAcquired = reconnectCoordinator.tryAcquireReconnectLock(
                sessionId, Duration.ofSeconds(30));
            if (!lockAcquired) {
                log.info("[Monitor] 会话 {} 无法获取重连锁，可能有其他实例正在重连，跳过", sessionId);
                return;
            }
            log.info("[Monitor] 成功获取重连锁，开始外部重连：{}", sessionId);
        } catch (Exception e) {
            log.warn("[Monitor] 获取重连锁异常，跳过本次重连：{} - {}", sessionId, e.getMessage());
            return;
        }

        // 步骤6：更新状态为重连中
        updateStatusToReconnecting(sessionId);

        // 记录重连时间
        lastReconnectTimeMap.put(sessionId, System.currentTimeMillis());

        // 增加重连计数
        int reconnectCount = reconnectCountMap.merge(sessionId, 1, Integer::sum);

        log.info("[Monitor] 触发会话 {} 重连，第 {} 次重连", sessionId, reconnectCount);

        // 步骤7：异步执行重连
        new Thread(() -> {
            try {
                boolean success = ffmpegExecutor.reconnectSessionInternal(sessionId);
                if (success) {
                    log.info("[Monitor] 会话 {} 重连成功", sessionId);
                    reconnectCountMap.put(sessionId, 0);  // 重置重连计数
                    updateStatusToRunning(sessionId);    // 更新状态为运行中
                } else {
                    log.warn("[Monitor] 会话 {} 重连失败，将在下次检查时继续尝试", sessionId);
                    updateStatusToError(sessionId, "重连失败");
                }
            } catch (Exception e) {
                log.error("[Monitor] 会话 {} 重连异常: {}", sessionId, e.getMessage());
                updateStatusToError(sessionId, e.getMessage());
            } finally {
                // 【重要】释放 Redis 锁
                reconnectCoordinator.releaseReconnectLock(sessionId);
            }
        }, "reconnect-" + sessionId).start();
    }

    // ============================================
    // 状态更新方法
    // ============================================
    /**
     * 更新进程状态到 Redis
     *
     * @param session         会话对象
     * @param idleDurationSec 空闲时长（秒）
     */
    public void updateProcessStatus(FrameExtractionSession session, long idleDurationSec) {
        String sessionId = session.getSessionId();
        try {
            // 获取进程信息
            Process process = getProcess(sessionId);
            boolean processAlive = process != null && process.isAlive();
            Long pid = null;
            if (processAlive) {
                try {
                    pid = process.pid();
                } catch (Exception e) {
                    // 忽略，某些 JVM 可能不支持
                }
            }

            // 获取最后帧时间
            Long lastFrameTime = getLastFrameTime(session);

            // 构建状态对象
            ProcessMonitorStatus status = ProcessMonitorStatus.builder()
                .sessionId(sessionId)
                .streamUrl(session.getStreamUrl())
                .taskType(session.getTaskType())
                .childrenType(session.getChildrenType())
                .streamId(session.getStreamId())
                .status(determineStatus(session, processAlive))
                .lastHeartbeat(System.currentTimeMillis())
                .lastFrameTime(lastFrameTime)
                .processAlive(processAlive)
                .reconnectCount(reconnectCountMap.getOrDefault(sessionId, 0))
                .startTime(getStartTime(sessionId))
                .pid(pid)
                .frameCount(getFrameCount(session))
                .idleDurationSec(idleDurationSec)
                .build();

            // 存储到 Redis
            saveStatusToRedis(sessionId, status);

            log.debug("[Monitor] 更新会话状态: {}, 进程存活: {}, 状态: {}, 空闲: {}秒",
                sessionId, processAlive, status.getStatus(), idleDurationSec);

        } catch (Exception e) {
            // 捕获租户上下文问题等异常，使用 debug 级别避免日志刷屏
            log.debug("[Monitor] 更新会话 {} 状态异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 更新状态为重连中
     */
    private void updateStatusToReconnecting(String sessionId) {
        ProcessMonitorStatus status = getProcessStatus(sessionId);
        if (status != null) {
            status.setStatus(ProcessMonitorStatus.STATUS_RECONNECTING);
            status.setLastHeartbeat(System.currentTimeMillis());
            status.setReconnectCount(reconnectCountMap.getOrDefault(sessionId, 0));
            saveStatusToRedis(sessionId, status);
        }
    }

    /**
     * 更新状态为运行中
     */
    private void updateStatusToRunning(String sessionId) {
        ProcessMonitorStatus status = getProcessStatus(sessionId);
        if (status != null) {
            status.setStatus(ProcessMonitorStatus.STATUS_RUNNING);
            status.setLastHeartbeat(System.currentTimeMillis());
            status.setLastFrameTime(System.currentTimeMillis());
            status.setProcessAlive(true);
            saveStatusToRedis(sessionId, status);
        }
    }

    /**
     * 更新状态为错误
     */
    private void updateStatusToError(String sessionId, String errorMessage) {
        ProcessMonitorStatus status = getProcessStatus(sessionId);
        if (status != null) {
            status.setStatus(ProcessMonitorStatus.STATUS_ERROR);
            status.setErrorMessage(errorMessage);
            status.setLastHeartbeat(System.currentTimeMillis());
            saveStatusToRedis(sessionId, status);
        }
    }

    /**
     * 确定进程状态
     */
    private String determineStatus(FrameExtractionSession session, boolean processAlive) {
        if (!processAlive) {
            return ProcessMonitorStatus.STATUS_STOPPED;
        }
        if (!session.isRunning()) {
            return ProcessMonitorStatus.STATUS_STOPPED;
        }
        return ProcessMonitorStatus.STATUS_RUNNING;
    }

    // ============================================
    // 心跳上报（由 Session 调用）
    // ============================================
    /**
     * 重置帧计数缓存（重连后调用）
     * <p>
     * 重连后新进程的帧计数从 0 开始，需要清除旧的帧计数缓存，
     * 否则下次监控检查时会误判为帧计数无增长。
     * </p>
     *
     * @param sessionId 会话ID
     */
    public void resetFrameCountCache(String sessionId) {
        lastFrameCountMap.remove(sessionId);
        log.info("[Monitor] 重置帧计数缓存: {}", sessionId);
    }

    /**
     * 上报心跳到 Redis
     * <p>由 FrameExtractionSession 调用，定期上报心跳</p>
     *
     * @param sessionId 会话ID
     */
    public void reportHeartbeat(String sessionId) {
        String heartbeatKey = HEARTBEAT_PREFIX + sessionId;
        try {
            RedisUtils.setCacheObject(heartbeatKey, System.currentTimeMillis(),
                Duration.ofMinutes(2));
        } catch (Exception e) {
            log.warn("[Monitor] 上报心跳失败: {} - {}", sessionId, e.getMessage());
        }
    }

    /**
     * 上报心跳和帧计数到 Redis
     * <p>
     * 由 FrameExtractionSession 的心跳线程调用，包含更详细的状态信息。
     * 此方法捕获所有异常，确保不影响主流程。
     * </p>
     *
     * @param sessionId     会话ID
     * @param frameCount    当前帧计数
     * @param lastFrameTime 最后帧时间
     */
    public void reportHeartbeatWithFrameCount(String sessionId, long frameCount, long lastFrameTime) {
        try {
            // 更新心跳时间
            String heartbeatKey = HEARTBEAT_PREFIX + sessionId;
            RedisUtils.setCacheObject(heartbeatKey, System.currentTimeMillis(), Duration.ofMinutes(2));

            // 更新状态中的帧信息
            ProcessMonitorStatus status = getProcessStatus(sessionId);
            if (status != null) {
                status.setLastHeartbeat(System.currentTimeMillis());
                status.setLastFrameTime(lastFrameTime);
                status.setFrameCount(frameCount);
                status.setIdleDurationSec((System.currentTimeMillis() - lastFrameTime) / 1000);
                saveStatusToRedis(sessionId, status);
            }
        } catch (Exception e) {
            log.debug("[Monitor] 上报心跳失败（可能是租户上下文问题）: {} - {}", sessionId, e.getMessage());
        }
    }

    // ============================================
    // 会话注册与清理
    // ============================================
    /**
     * 注册新会话
     * <p>在会话启动时调用（由 FFmpegExecutor 调用）</p>
     *
     * @param sessionId    会话ID
     * @param streamUrl    流地址
     * @param taskType     任务类型
     * @param childrenType 子类型
     * @param streamId     流ID
     */
    public void registerSession(String sessionId, String streamUrl,
                                Integer taskType, String childrenType, String streamId) {
        try {
            ProcessMonitorStatus status = ProcessMonitorStatus.builder()
                .sessionId(sessionId)
                .streamUrl(streamUrl)
                .taskType(taskType)
                .childrenType(childrenType)
                .streamId(streamId)
                .status(ProcessMonitorStatus.STATUS_RUNNING)
                .lastHeartbeat(System.currentTimeMillis())
                .lastFrameTime(System.currentTimeMillis())
                .processAlive(true)
                .reconnectCount(0)
                .startTime(System.currentTimeMillis())
                .frameCount(0L)
                .idleDurationSec(0L)
                .runningDurationSec(0L)
                .build();

            saveStatusToRedis(sessionId, status);
            reconnectCountMap.put(sessionId, 0);

            log.info("[Monitor] 注册会话: {}", sessionId);
        } catch (Exception e) {
            log.error("[Monitor] 注册会话 {} 失败: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 清理会话状态
     * <p>在会话停止时调用（由 FFmpegExecutor 和 Session 调用）</p>
     *
     * @param sessionId 会话ID
     */
    public void cleanupSession(String sessionId) {
        cleanupRedisStatus(sessionId);
        lastReconnectTimeMap.remove(sessionId);
        reconnectCountMap.remove(sessionId);
        lastFrameCountMap.remove(sessionId);
        log.info("[Monitor] 清理会话: {}", sessionId);
    }

    // ============================================
    // 查询方法
    // ============================================
    /**
     * 获取所有进程状态
     *
     * @return 进程状态列表
     */
    public List<ProcessMonitorStatus> getAllProcessStatus() {
        List<ProcessMonitorStatus> result = new ArrayList<>();
        try {
            Collection<String> keys = RedisUtils.keys(MONITOR_PREFIX + "*");
            for (String key : keys) {
                try {
                    String json = RedisUtils.getCacheObject(key);
                    if (json != null) {
                        ProcessMonitorStatus status = objectMapper.readValue(json, ProcessMonitorStatus.class);
                        result.add(status);
                    }
                } catch (Exception e) {
                    log.warn("[Monitor] 解析状态 {} 失败: {}", key, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("[Monitor] 获取所有进程状态失败: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 获取单个进程状态
     *
     * @param sessionId 会话ID
     * @return 进程状态
     */
    public ProcessMonitorStatus getProcessStatus(String sessionId) {
        String statusKey = MONITOR_PREFIX + sessionId;
        try {
            String json = RedisUtils.getCacheObject(statusKey);
            if (json != null) {
                return objectMapper.readValue(json, ProcessMonitorStatus.class);
            }
        } catch (Exception e) {
            log.debug("[Monitor] 获取会话 {} 状态失败（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
        return null;
    }

    // ============================================
    // 私有辅助方法
    // ============================================
    /**
     * 保存状态到 Redis
     */
    private void saveStatusToRedis(String sessionId, ProcessMonitorStatus status) {
        String statusKey = MONITOR_PREFIX + sessionId;
        try {
            String json = objectMapper.writeValueAsString(status);
            RedisUtils.setCacheObject(statusKey, json, Duration.ofMinutes(STATUS_TTL_MIN));
        } catch (Exception e) {
            log.debug("[Monitor] 保存状态到 Redis 失败（可能是租户上下文问题）: {} - {}", sessionId, e.getMessage());
        }
    }

    /**
     * 清理 Redis 状态
     */
    private void cleanupRedisStatus(String sessionId) {
        try {
            RedisUtils.deleteObject(MONITOR_PREFIX + sessionId);
            RedisUtils.deleteObject(HEARTBEAT_PREFIX + sessionId);
        } catch (Exception e) {
            log.debug("[Monitor] 清理 Redis 状态失败（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 获取进程对象
     */
    private Process getProcess(String sessionId) {
        return ffmpegExecutor.getProcess(sessionId);
    }

    /**
     * 获取最后帧时间
     * <p>
     * 【重要】通过反射获取 Session 内部的 lastFrameTime。
     * 如果反射失败，返回 null 而非当前时间，避免隐藏问题。
     * </p>
     */
    private Long getLastFrameTime(FrameExtractionSession session) {
        try {
            java.lang.reflect.Field field = FrameExtractionSession.class.getDeclaredField("lastFrameTime");
            field.setAccessible(true);
            java.util.concurrent.atomic.AtomicLong lastFrameTime =
                (java.util.concurrent.atomic.AtomicLong) field.get(session);
            return lastFrameTime.get();
        } catch (Exception e) {
            log.warn("[Monitor] 获取会话 {} 的 lastFrameTime 失败: {}",
                session.getSessionId(), e.getMessage());
            return null;
        }
    }

    /**
     * 获取帧计数
     * <p>通过反射获取 Session 内部的 frameCounter</p>
     */
    private Long getFrameCount(FrameExtractionSession session) {
        try {
            java.lang.reflect.Field field = FrameExtractionSession.class.getDeclaredField("frameCounter");
            field.setAccessible(true);
            java.util.concurrent.atomic.LongAdder frameCounter =
                (java.util.concurrent.atomic.LongAdder) field.get(session);
            return frameCounter.longValue();
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * 获取会话启动时间（从 Redis 状态获取）
     */
    private Long getStartTime(String sessionId) {
        ProcessMonitorStatus status = getProcessStatus(sessionId);
        return status != null ? status.getStartTime() : System.currentTimeMillis();
    }
}
