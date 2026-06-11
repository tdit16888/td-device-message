package org.td.message.ffmpeg.config;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.exception.FFmpegExecutionException;
import org.td.message.ffmpeg.exception.FrameExtractionSession;
import org.td.message.ffmpeg.exception.ReconnectStrategy;
import org.td.message.ffmpeg.monitor.ProcessMonitorService;
import org.td.message.ffmpeg.service.FrameConsumerService;
import org.td.message.ffmpeg.service.ReconnectCoordinatorService;
import org.td.message.task.service.TdCameraTaskService;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.sse.service.SseClientService;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/**
 * FFmpeg 执行器
 * <p>
 * 核心职责：
 * 1. 管理 FFmpeg 进程的创建、监控和销毁
 * 2. 维护会话与进程的映射关系
 * 3. 提供内部重连和外部重连的实现
 * 4. 构建 FFmpeg 命令行参数
 * 5. 管理 SSE 连接的生命周期
 * </p>
 *
 * <p>
 * 设计原则：
 * 1. 每个会话完全独立，互不影响
 * 2. 进程创建和销毁线程安全（使用 ConcurrentHashMap）
 * 3. 会话状态清晰可追踪
 * 4. 使用 Redis 协调重连，支持多实例部署
 * </p>
 *
 * <p>
 * 重连流程（调用关系）：
 * - 内部重连：Session.run() -> doReconnect() -> reconnectSessionInternal() -> updateProcess()
 * - 外部重连：ProcessMonitorService -> triggerReconnect() -> reconnectSessionInternal() -> updateProcess()
 * </p>
 */
@Component
@Slf4j
public class FFmpegExecutor {

    // ============================================
    // 依赖注入
    // ============================================
    /** FFmpeg 配置 */
    private final FFmpegConfig config;
    /** 监控指标注册器 */
    private final MeterRegistry meterRegistry;
    /** 重连策略（暂未使用，保留用于扩展） */
    private final ReconnectStrategy reconnectStrategy;
    /** SSE 客户端服务 */
    private final SseClientService sseClientService;
    /** 重连协调服务（Redis 分布式锁） */
    private final ReconnectCoordinatorService reconnectCoordinator;
    /** 进程监控服务 */
    private final ProcessMonitorService processMonitorService;
    /** 任务服务（用于重连时重新关联任务） */
    private final TdCameraTaskService cameraTaskService;

    // ============================================
    // 会话管理（线程安全）
    // ============================================
    /** 会话映射：sessionId -> FrameExtractionSession */
    private final ConcurrentHashMap<String, FrameExtractionSession> sessions = new ConcurrentHashMap<>();
    /** 进程映射：sessionId -> Process */
    private final ConcurrentHashMap<String, Process> processes = new ConcurrentHashMap<>();
    /** 流地址映射：sessionId -> streamUrl */
    private final ConcurrentHashMap<String, String> streamUrls = new ConcurrentHashMap<>();
    /** 消费者映射：sessionId -> FrameConsumerService */
    private final ConcurrentHashMap<String, FrameConsumerService> consumers = new ConcurrentHashMap<>();

    // ============================================
    // 构造函数
    // ============================================
    public FFmpegExecutor(FFmpegConfig config, MeterRegistry meterRegistry,
                          ReconnectStrategy reconnectStrategy, SseClientService sseClientService,
                          ReconnectCoordinatorService reconnectCoordinator,
                          @Lazy ProcessMonitorService processMonitorService,
                          TdCameraTaskService cameraTaskService) {
        this.config = config;
        this.meterRegistry = meterRegistry;
        this.reconnectStrategy = reconnectStrategy;
        this.sseClientService = sseClientService;
        this.reconnectCoordinator = reconnectCoordinator;
        this.processMonitorService = processMonitorService;
        this.cameraTaskService = cameraTaskService;

        log.info("FFmpegExecutor 初始化, ffmpeg={}", config.getEffectiveFfmpegPath());
    }

    // ============================================
    // 会话生命周期管理
    // ============================================
    /**
     * 启动帧提取会话
     * <p>
     * 执行步骤：
     * 1. 检查会话是否已存在（防止重复启动）
     * 2. 清理旧资源
     * 3. 创建 FFmpeg 进程
     * 4. 创建 FrameExtractionSession 对象
     * 5. 注册到监控服务
     * 6. 启动会话主线程
     * </p>
     *
     * @param streamUrl      RTSP 流地址
     * @param sessionId      会话唯一标识
     * @param frameConsumer  帧消费者服务
     * @param taskType       任务类型
     * @param childrenType   子设备类型
     * @param streamId       流标识
     * @return 帧提取会话对象
     */
    public FrameExtractionSession startFrameExtraction(String streamUrl, String sessionId,
                                                       FrameConsumerService frameConsumer,
                                                       Integer taskType, String childrenType, String streamId) {
        // 步骤1：检查会话是否已存在
        FrameExtractionSession existing = sessions.get(sessionId);
        if (existing != null) {
            log.warn("[{}] Session already exists", sessionId);
            return existing;
        }

        try {
            // 步骤2：清理旧资源
            frameConsumer.cleanVideoSource(sessionId);

            // 步骤3：构建 FFmpeg 命令
            List<String> command = buildCommand(streamUrl);
            log.info("[{}] Starting process, command={}", sessionId, String.join(" ", command));

            // 步骤4：创建进程
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);  // 合并 stderr 到 stdout
            Process process = pb.start();

            // 步骤5：注册会话信息
            processes.put(sessionId, process);
            streamUrls.put(sessionId, streamUrl);
            consumers.put(sessionId, frameConsumer);

            // 步骤6：创建会话对象
            // 注意：Session 构造函数中会启动工作线程和主线程
            FrameExtractionSession session = new FrameExtractionSession(
                sessionId, streamUrl, taskType, childrenType, streamId,
                process, frameConsumer, meterRegistry, this, reconnectCoordinator,
                processMonitorService, cameraTaskService
            );

            // 步骤7：注册会话
            FrameExtractionSession old = sessions.put(sessionId, session);
            if (old != null) {
                // 如果有旧会话，先停止它
                log.warn("[{}] Replaced existing session", sessionId);
                old.stop();
            }

            // 步骤8：注册到监控服务
            if (processMonitorService != null) {
                processMonitorService.registerSession(sessionId, streamUrl, taskType, childrenType, streamId);
            }

            // 步骤9：启动会话主线程（FrameExtractionSession.run()）
            Thread processingThread = new Thread(session, "ffmpeg-output-" + sessionId);
            processingThread.setDaemon(true);
            processingThread.start();

            log.info("[{}] Session started, stream={}", sessionId, streamUrl);
            meterRegistry.counter("ffmpeg.session.started", "session", sessionId).increment();

            return session;

        } catch (IOException e) {
            log.error("[{}] Failed to start: {}", sessionId, e.getMessage(), e);
            meterRegistry.counter("ffmpeg.session.failed", "session", sessionId).increment();
            throw new FFmpegExecutionException("Failed to start FFmpeg: " + streamUrl, e);
        }
    }

    /**
     * 重新连接会话（内部重连和外部重连的公共执行逻辑）
     * <p>
     * 此方法是重连的核心实现，被以下调用：
     * - FrameExtractionSession.doReconnect()（内部重连）
     * - ProcessMonitorService.triggerReconnect()（外部重连）
     * </p>
     *
     * <p>
     * 执行步骤：
     * 1. 验证会话和流地址存在
     * 2. 销毁旧进程
     * 3. 断开 SSE 连接
     * 4. 创建新 FFmpeg 进程
     * 5. 验证进程存活
     * 6. 更新进程映射
     * 7. 更新 Session 的进程引用（触发 ensureWorkersRunning）
     * 8. 重置监控服务的帧计数缓存
     * 9. 重新建立 SSE 连接
     * </p>
     *
     * @param sessionId 会话ID
     * @return true 表示重连成功，false 表示失败
     */
    public boolean reconnectSessionInternal(String sessionId) {
        // 步骤1：验证会话和流地址存在
        String streamUrl = streamUrls.get(sessionId);
        if (streamUrl == null) {
            log.warn("[{}] 无法重新连接：找不到流 URL", sessionId);
            return false;
        }

        FrameExtractionSession session = sessions.get(sessionId);
        if (session == null) {
            log.warn("[{}] 无法重新连接：会话不存在", sessionId);
            return false;
        }

        // 步骤2：销毁旧进程
        Process oldProcess = processes.get(sessionId);
        if (oldProcess != null && oldProcess.isAlive()) {
            log.info("[{}] 销毁旧进程...", sessionId);
            oldProcess.destroy();
            try {
                // 等待最多 2 秒让进程正常退出
                if (!oldProcess.waitFor(2, TimeUnit.SECONDS)) {
                    // 2 秒后仍未退出，强制销毁
                    oldProcess.destroyForcibly();
                    oldProcess.waitFor(1, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                oldProcess.destroyForcibly();
            }
            log.info("[{}] 旧进程已销毁", sessionId);
        }

        // 步骤3：断开 SSE 连接
        disconnectSse(sessionId);

        Process newProcess = null;
        try {
            // 步骤4：启动新的 FFmpeg 进程
            List<String> command = buildCommand(streamUrl);
            log.info("[{}] 启动新进程，命令：{}", sessionId, String.join(" ", command));

            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);
            newProcess = processBuilder.start();

            // 步骤5：检查进程是否立即退出
            Thread.sleep(500);
            if (!newProcess.isAlive()) {
                log.warn("[{}] FFmpeg 进程启动后立即退出，退出码：{}", sessionId, newProcess.exitValue());
                return false;
            }

            // 步骤6：更新进程映射
            processes.put(sessionId, newProcess);

            // 步骤7：更新 session 的进程引用
            // 【关键】此方法会：
            // - 重置帧计数
            // - 重启 stderr 消费者
            // - 确保工作线程运行
            session.updateProcess(newProcess);

            // 步骤8：重置监控服务的帧计数缓存
            // 【重要】重连后帧计数从 0 开始，需要清除旧缓存避免误判
            if (processMonitorService != null) {
                processMonitorService.resetFrameCountCache(sessionId);
            }

            // 步骤9：重新建立 SSE 连接
            reconnectSse(sessionId);

            log.info("[{}] 重连成功，新进程已启动", sessionId);
            return true;

        } catch (Exception e) {
            log.error("[{}] 重连失败: {}", sessionId, e.getMessage(), e);
            meterRegistry.counter("ffmpeg.reconnect.error").increment();

            // 清理失败的新进程
            if (newProcess != null && newProcess.isAlive()) {
                newProcess.destroyForcibly();
            }

            return false;
        }
    }

    /**
     * 停止会话
     * <p>
     * 执行步骤：
     * 1. 移除并停止 Session
     * 2. 销毁进程
     * 3. 断开 SSE 连接
     * 4. 清理各种映射
     * 5. 清理 Redis 数据
     * 6. 清理监控状态
     * </p>
     *
     * @param sessionId 会话ID
     */
    public void stopFrameExtraction(String sessionId) {
        log.info("[{}] Stopping session", sessionId);

        // 步骤1：移除并停止会话
        FrameExtractionSession session = sessions.remove(sessionId);
        if (session != null) {
            session.stop();  // 会停止所有工作线程
        }

        // 步骤2：销毁进程
        Process process = processes.remove(sessionId);
        if (process != null && process.isAlive()) {
            process.destroy();
            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }

        // 步骤3：断开 SSE
        disconnectSse(sessionId);

        // 步骤4：清理映射
        streamUrls.remove(sessionId);
        consumers.remove(sessionId);

        // 步骤5：清理 Redis 中的重连数据（双重保险，session.stop() 也会清理）
        reconnectCoordinator.cleanupReconnectData(sessionId);

        // 步骤6：清理监控状态
        if (processMonitorService != null) {
            processMonitorService.cleanupSession(sessionId);
        }

        log.info("[{}] Session stopped", sessionId);
        meterRegistry.counter("ffmpeg.session.stopped", "session", sessionId).increment();
    }

    // ============================================
    // SSE 连接管理
    // ============================================
    /**
     * 断开 SSE 连接
     * <p>
     * 在重连 FFmpeg 进程之前调用，先断开与服务器的 SSE 连接。
     * FFmpeg 进程重启后需要重新建立 SSE 连接。
     * </p>
     *
     * @param sessionId 会话ID
     */
    private void disconnectSse(String sessionId) {
        try {
            sseClientService.disconnectSse(sessionId);
            sseClientService.cleanVideoSource(sessionId);
        } catch (Exception e) {
            log.warn("[{}] Failed to disconnect SSE: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 重连 SSE
     * <p>
     * 在 FFmpeg 进程重连成功后调用，重新建立与服务器的 SSE 连接。
     * </p>
     *
     * @param sessionId 会话ID
     */
    private void reconnectSse(String sessionId) {
        try {
            SseConnection conn = sseClientService.getActiveConnectionByClientId(sessionId);
            if (conn != null) {
                sseClientService.connectToServiceForReconnect(conn, sessionId);
            }
        } catch (Exception e) {
            log.warn("[{}] Failed to reconnect SSE: {}", sessionId, e.getMessage());
        }
    }

    // ============================================
    // 流验证
    // ============================================
    /**
     * 验证流是否可访问
     * <p>
     * 优先使用 ffprobe（如果有），否则使用 ffmpeg 尝试读取。
     * </p>
     *
     * @param streamUrl RTSP 流地址
     * @return true 表示流可访问
     */
    public boolean validateStream(String streamUrl) {
        if (config.hasFfprobe()) {
            return validateWithFfprobe(streamUrl);
        }
        return validateWithFfmpeg(streamUrl);
    }

    /**
     * 使用 ffprobe 验证流
     */
    private boolean validateWithFfprobe(String streamUrl) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                config.getEffectiveFfprobePath(),
                "-v", "error",
                "-rtsp_transport", "tcp",
                "-i", streamUrl,
                "-show_entries", "stream=codec_type",
                "-of", "csv=p=0"
            );
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean ok = p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0;
            if (!ok && p.isAlive()) {
                p.destroyForcibly();
            }
            return ok;
        } catch (Exception e) {
            // ffprobe 失败，回退到 ffmpeg
            return validateWithFfmpeg(streamUrl);
        }
    }

    /**
     * 使用 ffmpeg 验证流
     */
    private boolean validateWithFfmpeg(String streamUrl) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                config.getEffectiveFfmpegPath(),
                "-v", "error",
                "-rtsp_transport", "tcp",
                "-i", streamUrl,
                "-t", "1",
                "-f", "null", "-"
            );
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean ok = p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0;
            if (!ok && p.isAlive()) {
                p.destroyForcibly();
            }
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    // ============================================
    // FFmpeg 命令构建
    // ============================================
    /**
     * 构建 FFmpeg 命令行参数
     * <p>
     * 优化的 RTSP 流读取配置：
     * - 使用 TCP 传输（比 UDP 更可靠）
     * - 低延迟配置（nobuffer, low_delay）
     * - JPEG 输出（image2pipe）
     * - 帧率 20fps
     * - 允许 FFmpeg 自动重连（reconnect 参数）
     * </p>
     *
     * @param streamUrl RTSP 流地址
     * @return FFmpeg 命令参数列表
     */
    private List<String> buildCommand(String streamUrl) {
        List<String> cmd = new ArrayList<>();

        // 1. FFmpeg 可执行文件路径
        cmd.add(config.getEffectiveFfmpegPath());

        // 2. 日志级别（只输出警告和错误）
        cmd.add("-loglevel");
        cmd.add("warning");

        // 3. RTSP 特定配置
        if (streamUrl.startsWith("rtsp://")) {
            // 使用 TCP 传输（更可靠，适合网络不稳定场景）
            cmd.add("-rtsp_transport");
            cmd.add("tcp");
            // 连接超时 30 秒
            cmd.add("-timeout");
            cmd.add("30000000");

            // 如果 URL 包含查询参数，限制只接收视频流
            if (streamUrl.contains("?")) {
                cmd.add("-allowed_media_types");
                cmd.add("video");
            }
        } else {
            // 非 RTSP 协议的超时配置
            cmd.add("-timeout");
            cmd.add("30000000");
            cmd.add("-protocol_whitelist");
            cmd.add("file,http,https,tcp,tls,crypto");
        }

        // 4. 输入源
        cmd.add("-i");
        cmd.add(streamUrl);

        // 5. 低延迟优化配置
        cmd.addAll(Arrays.asList(
            "-fflags", "nobuffer+flush_packets",       // 禁用缓冲区
            "-avioflags", "direct",     // 直接 I/O
            "-flags", "low_delay",      // 低延迟模式
            "-max_delay", "1000",      // 最大延迟 1 秒
            "-probesize", "32",         // 探测缓冲区大小
            "-analyzeduration", "0"    // 快速分析
        ));

        // 6. 输出配置
        cmd.addAll(Arrays.asList(
            "-use_wallclock_as_timestamps", "1",  // 使用系统时钟作为时间戳
            "-strict", "experimental",
            "-f", "image2pipe",                     // 输出为图像管道
            "-c:v", "mjpeg",                        // JPEG 编码
            "-r", "25",                             // 帧率 25fps（提高以覆盖更多人脸）
            "-q:v", "2",                            // JPEG 质量
            "-threads", "4",                        // 使用 2 个线程
            "-preset", "ultrafast",                 // 最快编码速度
            "-tune", "zerolatency",                 // 零延迟调优
            // FFmpeg 内置重连参数（作为备用）
            "-reconnect", "1",
            "-reconnect_at_eof", "1",
            "-reconnect_streamed", "1",
            "-reconnect_delay_max", "5",
            "pipe:1"                                // 输出到 stdout
        ));

        return cmd;
    }

    // ============================================
    // 查询方法
    // ============================================
    /**
     * 获取会话对象
     *
     * @param sessionId 会话ID
     * @return Session 对象，不存在返回 null
     */
    public FrameExtractionSession getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    /**
     * 获取 FFmpeg 进程
     *
     * @param sessionId 会话ID
     * @return Process 对象，不存在返回 null
     */
    public Process getProcess(String sessionId) {
        return processes.get(sessionId);
    }

    /**
     * 获取所有活跃会话ID
     *
     * @return 会话ID集合
     */
    public Set<String> getActiveSessionIds() {
        return Collections.unmodifiableSet(sessions.keySet());
    }

    /**
     * 关闭所有会话
     * <p>
     * 应用关闭时调用，优雅地停止所有会话。
     * </p>
     */
    public void shutdown() {
        log.info("Shutting down all sessions...");

        // 复制 ID 避免并发修改
        Set<String> ids = new HashSet<>(sessions.keySet());
        for (String id : ids) {
            try {
                stopFrameExtraction(id);
            } catch (Exception e) {
                log.warn("[{}] Error during shutdown: {}", id, e.getMessage());
            }
        }

        log.info("All sessions shut down");
    }
}
