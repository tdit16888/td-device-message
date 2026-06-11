package org.td.message.ffmpeg.exception;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.td.common.core.domain.Result;
import org.td.message.ffmpeg.config.FFmpegExecutor;
import org.td.message.ffmpeg.monitor.ProcessMonitorService;
import org.td.message.ffmpeg.service.FrameConsumerService;
import org.td.message.ffmpeg.service.ReconnectCoordinatorService;
import org.td.message.ffmpeg.service.impl.ReconnectCoordinatorServiceImpl;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.domain.bo.TdCameraTaskBo;
import org.td.message.task.service.TdCameraTaskService;

import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;

/**
 * FFmpeg 帧提取会话
 * <p>
 * 功能说明：
 * 1. 管理 FFmpeg 子进程的生命周期
 * 2. 从 FFmpeg 输出流中解析 JPEG 帧
 * 3. 使用双缓冲队列实现帧的异步处理和有序发送
 * 4. 支持自动重连机制（内部重连 + 外部监控重连）
 * 5. 使用 Redis 分布式锁协调多实例环境下的重连操作
 * </p>
 *
 * <p>
 * 重连机制说明：
 * - 内部重连：由 Session 主线程检测到进程终止/流断开时触发
 * - 外部重连：由 ProcessMonitorService 定时任务检测异常后触发
 * - 两者通过 Redis 分布式锁协调，避免同时执行
 * </p>
 */
@Slf4j
public class FrameExtractionSession implements Runnable {

    // ============================================
    // 内部类：帧数据封装
    // ============================================
    @Getter
    private static final class FrameData {
        /** 帧序号（全局递增） */
        private final long frameId;
        /** 帧采集时间戳 */
        private final long timestamp;
        /** 原始 JPEG 数据 */
        private final byte[] rawData;
        /** Base64 编码缓存（懒加载） */
        private volatile String base64Cache;

        FrameData(long frameId, long timestamp, byte[] rawData) {
            this.frameId = frameId;
            this.timestamp = timestamp;
            this.rawData = rawData;
        }

        /**
         * 获取 Base64 编码（带缓存）
         */
        String getBase64() {
            if (base64Cache == null) {
                base64Cache = Base64.getEncoder().encodeToString(rawData);
            }
            return base64Cache;
        }
    }

    // ============================================
    // 核心成员变量
    // ============================================
    /** 会话唯一标识（格式：cameraId_taskType） */
    @Getter
    private final String sessionId;
    /** 摄像头ID（从sessionId解析） */
    @Getter
    private final Long cameraId;
    /** RTSP 流地址 */
    @Getter
    private final String streamUrl;
    /** 任务类型 */
    @Getter
    private final Integer taskType;
    /** 子设备类型 */
    @Getter
    private final String childrenType;
    /** 流标识 */
    @Getter
    private final String streamId;

    /** FFmpeg 进程引用（volatile 支持重连时更新） */
    private volatile Process process;
    /** 帧消费者服务 */
    private final FrameConsumerService frameConsumer;
    /** 监控指标注册器 */
    private final MeterRegistry meterRegistry;
    /** FFmpeg 执行器（用于创建新进程） */
    private final FFmpegExecutor ffmpegExecutor;
    /** 重连协调服务（Redis 锁） */
    private final ReconnectCoordinatorService reconnectCoordinator;
    /** 进程监控服务（心跳上报） */
    private final ProcessMonitorService processMonitorService;
    /** 任务服务（用于重连时重新关联任务） */
    private final TdCameraTaskService cameraTaskService;

    /** 全局帧计数器（用于分配 frameId） */
    private final LongAdder frameCounter = new LongAdder();

    /**
     * 线程安全地获取下一个帧ID
     * <p>LongAdder 的 increment() 和 longValue() 需要原子执行</p>
     */
    private synchronized long nextFrameId() {
        frameCounter.increment();
        return frameCounter.longValue();
    }
    /** 已发送帧的时间戳记录（用于去重和清理） */
    @Getter
    private final ConcurrentHashMap<Long, Long> sentFrameTimestamps;

    /** 会话运行状态标志 */
    @Getter
    private volatile boolean running = true;

    /** 重连状态标志（本地 CAS，防止重复进入） */
    private final AtomicBoolean localReconnecting = new AtomicBoolean(false);

    // ============================================
    // 帧处理管道相关
    // ============================================
    /** 原始帧队列（生产者-消费者模式） */
    private final BlockingQueue<byte[]> rawFrameQueue;
    /** 帧编码工作线程池（处理原始帧 -> FrameData） */
    private volatile ExecutorService encodeWorkers;
    /** 有序发送执行器（按序发送帧给消费者） */
    private volatile ExecutorService senderExecutor;
    /** 待发送帧缓存（按 frameId 有序） */
    private final ConcurrentSkipListMap<Long, FrameData> pendingFrames;
    /** 下一个期望发送的帧序号 */
    private volatile long nextExpectedFrameId = 1;
    /** 发送锁（保护 pendingFrames 和有序发送） */
    private final ReentrantLock sendLock = new ReentrantLock();
    /** 帧就绪条件变量 */
    private final java.util.concurrent.locks.Condition frameAvailable = sendLock.newCondition();

    // ============================================
    // 健康检查相关
    // ============================================
    /** 最后收到帧的时间（用于检测无帧超时） */
    private final AtomicLong lastFrameTime;
    /** 健康检查定时器 */
    private final ScheduledExecutorService healthChecker;
    /** 心跳上报定时器 */
    private final ScheduledExecutorService heartbeatReporter;
    /** stderr 消费者线程 */
    private volatile Thread stderrConsumer;
    /** stderr 消费循环控制标志 */
    private volatile boolean stderrRunning = true;

    /** 上次健康检查时的帧计数（用于检测帧计数是否增长） */
    private final AtomicLong lastHealthCheckFrameCount = new AtomicLong(0);
    /** 连续无帧变化的健康检查次数 */
    private volatile int consecutiveNoFrameChecks = 0;

    // ============================================
    // 常量配置
    // ============================================
    /** 原始帧队列容量（增大容量，减少帧丢弃） */
    private static final int QUEUE_CAPACITY = 1500;
    /** 编码工作线程数量（增加线程处理高帧率） */
    private static final int ENCODE_THREADS = 4;
    /** 单帧最大允许大小（5MB） */
    private static final int MAX_FRAME_SIZE = 5 * 1024 * 1024;
    /** 帧清理间隔（每 N 帧执行一次） */
    private static final int CLEANUP_INTERVAL = 100;
    /** 健康检查间隔（秒）- 更频繁检查 */
    private static final long HEALTH_CHECK_INTERVAL_SEC = 2;
    /** 无帧超时时间（秒）- 更短超时，更快检测冻结 */
    private static final long NO_FRAME_TIMEOUT_SEC = 15;
    /** 连续多少次健康检查无帧变化后触发重连 */
    private static final int MAX_CONSECUTIVE_NO_FRAME_CHECKS = 2;
    /** 重连延迟（秒），两次重连之间的最小间隔 */
    private static final int RECONNECT_DELAY_SEC = 3;
    /** 最大重连尝试次数 */
    private static final int MAX_RECONNECT_ATTEMPTS = 100;
    /** 已发送帧时间戳缓存最大容量 */
    private static final int FRAME_BUFFER_MAX_SIZE = 2000;
    /** Redis 分布式锁的持有时间（秒） */
    private static final int LOCK_LEASE_TIME_SEC = 30;
    /** 帧堆积警告阈值（队列超过此值发出警告） */
    private static final int QUEUE_WARN_THRESHOLD = 800;
    /** 帧堆积严重阈值（超过此值触发紧急处理） */
    private static final int QUEUE_CRITICAL_THRESHOLD = 1200;

    // ============================================
    // 工具方法
    // ============================================
    /**
     * 从 sessionId 解析 cameraId
     * <p>sessionId 格式：cameraId_taskType，例如 "123_1"</p>
     *
     * @param sessionId 会话ID
     * @param taskType  任务类型
     * @return 摄像头ID
     */
    private Long parseCameraId(String sessionId, Integer taskType) {
        try {
            if (sessionId != null && sessionId.contains("_")) {
                String[] parts = sessionId.split("_");
                if (parts.length >= 1) {
                    return Long.parseLong(parts[0]);
                }
            }
        } catch (NumberFormatException e) {
            log.warn("[Session] 无法从sessionId解析cameraId：{}，使用默认值", sessionId);
        }
        return 0L;  // 默认值，实际使用时应该从配置或参数获取
    }

    // ============================================
    // 构造函数
    // ============================================
    public FrameExtractionSession(String sessionId, String streamUrl,
                                  Integer taskType, String childrenType,
                                  String streamId, Process process,
                                  FrameConsumerService frameConsumer, MeterRegistry meterRegistry,
                                  FFmpegExecutor ffmpegExecutor,
                                  ReconnectCoordinatorService reconnectCoordinator,
                                  ProcessMonitorService processMonitorService,
                                  TdCameraTaskService cameraTaskService) {
        this.sessionId = sessionId;
        // 解析 cameraId：sessionId 格式为 "cameraId_taskType"
        this.cameraId = parseCameraId(sessionId, taskType);
        this.streamUrl = streamUrl;
        this.taskType = taskType;
        this.childrenType = childrenType;
        this.streamId = streamId;
        this.process = process;
        this.frameConsumer = frameConsumer;
        this.meterRegistry = meterRegistry;
        this.ffmpegExecutor = ffmpegExecutor;
        this.reconnectCoordinator = reconnectCoordinator;
        this.processMonitorService = processMonitorService;
        this.cameraTaskService = cameraTaskService;
        this.sentFrameTimestamps = new ConcurrentHashMap<>();
        this.rawFrameQueue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
        this.pendingFrames = new ConcurrentSkipListMap<>();
        this.lastFrameTime = new AtomicLong(System.currentTimeMillis());

        // 初始化编码工作线程池
        this.encodeWorkers = Executors.newFixedThreadPool(ENCODE_THREADS, r -> {
            Thread t = new Thread(r);
            t.setName("encode-worker-" + sessionId + "-" + t.getId());
            t.setDaemon(true);
            return t;
        });

        // 初始化有序发送执行器
        this.senderExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r);
            t.setName("sender-" + sessionId);
            t.setDaemon(true);
            return t;
        });

        // 初始化健康检查定时器
        this.healthChecker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r);
            t.setName("health-checker-" + sessionId);
            t.setDaemon(true);
            return t;
        });

        // 初始化心跳上报定时器
        this.heartbeatReporter = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r);
            t.setName("heartbeat-reporter-" + sessionId);
            t.setDaemon(true);
            return t;
        });

        // 启动 stderr 消费者（防止 FFmpeg stderr 缓冲区满导致阻塞）
        startStderrConsumer();

        // 【关键】启动帧处理管道工作线程
        for (int i = 0; i < ENCODE_THREADS; i++) {
            encodeWorkers.submit(this::processFrameTask);
        }
        senderExecutor.submit(this::orderedSendTask);

        // 启动健康检查定时任务
        healthChecker.scheduleAtFixedRate(this::checkHealth, HEALTH_CHECK_INTERVAL_SEC,
            HEALTH_CHECK_INTERVAL_SEC, TimeUnit.SECONDS);

        // 启动心跳上报任务
        startHeartbeatReporter();

        log.info("[Session] 帧提取会话初始化完成：{}，流地址：{}", sessionId, streamUrl);
    }

    // ============================================
    // 主线程：帧提取循环
    // ============================================
    /**
     * 主运行循环
     * <p>
     * 职责：
     * 1. 持续从 FFmpeg 进程读取数据
     * 2. 解析 JPEG 帧（检测 0xFFD8 开头，0xFFD9 结尾）
     * 3. 检测进程状态，异常时触发重连
     * </p>
     */
    @Override
    public void run() {
        log.info("[Session] 帧提取会话开始：{}", sessionId);

        byte[] readBuffer = new byte[65536];  // 读取缓冲区
        byte[] frameBuffer = new byte[32768]; // JPEG 帧缓冲区
        int frameBufferPos = 0;               // 当前帧数据位置
        boolean inFrame = false;              // 是否处于帧解析状态

        while (running) {
            try {
                // 【重连后】获取最新的进程引用
                Process currentProcess = this.process;

                // 检查进程是否有效
                if (currentProcess == null || !currentProcess.isAlive()) {
                    log.warn("[Session] 进程无效或已终止，触发自动重连：{}", sessionId);
                    doReconnect();  // 触发内部重连
                    continue;
                }

                InputStream inputStream = currentProcess.getInputStream();

                // 内层循环：持续读取流数据
                while (running) {
                    // 检查进程是否还活着
                    if (!currentProcess.isAlive()) {
                        log.warn("[Session] FFmpeg进程已终止：{}", sessionId);
                        break;  // 跳出内层循环，外层会触发重连
                    }

                    // 检查是否有数据可读（非阻塞检查）
                    int available = inputStream.available();
                    if (available <= 0) {
                        Thread.sleep(50);
                        continue;
                    }

                    // 读取数据
                    int bytesRead = inputStream.read(readBuffer, 0, Math.min(available, readBuffer.length));

                    if (bytesRead == -1) {
                        // 流结束
                        log.info("[Session] 流已结束（EOF）：{}", sessionId);
                        break;
                    }

                    if (bytesRead == 0) {
                        continue;
                    }

                    // 解析 JPEG 帧
                    // JPEG 帧以 0xFF 0xD8 开头，以 0xFF 0xD9 结尾
                    for (int i = 0; i < bytesRead; i++) {
                        int b = readBuffer[i] & 0xFF;

                        if (!inFrame) {
                            // 查找帧开始标记 0xFF 0xD8
                            if (b == 0xFF && i + 1 < bytesRead && (readBuffer[i + 1] & 0xFF) == 0xD8) {
                                inFrame = true;
                                frameBufferPos = 0;
                                // 确保缓冲区足够大
                                if (frameBuffer.length < 2) {
                                    frameBuffer = new byte[32768];
                                }
                                frameBuffer[frameBufferPos++] = (byte) 0xFF;
                                frameBuffer[frameBufferPos++] = (byte) 0xD8;
                                i++; // 跳过下一个字节（已处理）
                            }
                        } else {
                            // 正在解析帧内容

                            // 动态扩容
                            if (frameBufferPos >= frameBuffer.length) {
                                int newCapacity = Math.min(frameBuffer.length * 2, MAX_FRAME_SIZE + 1024);
                                if (newCapacity <= frameBuffer.length) {
                                    // 超出最大限制，放弃此帧
                                    inFrame = false;
                                    meterRegistry.counter("ffmpeg.frame.too_large").increment();
                                    continue;
                                }
                                byte[] newBuffer = new byte[newCapacity];
                                System.arraycopy(frameBuffer, 0, newBuffer, 0, frameBufferPos);
                                frameBuffer = newBuffer;
                            }

                            frameBuffer[frameBufferPos++] = (byte) b;

                            // 查找帧结束标记 0xFF 0xD9
                            if (b == 0xD9 && frameBufferPos >= 2 && (frameBuffer[frameBufferPos - 2] & 0xFF) == 0xFF) {
                                // 完整帧解析完成
                                if (frameBufferPos <= MAX_FRAME_SIZE) {
                                    byte[] frameData = new byte[frameBufferPos];
                                    System.arraycopy(frameBuffer, 0, frameData, 0, frameBufferPos);
                                    offerRawFrame(frameData);  // 放入处理队列
                                } else {
                                    meterRegistry.counter("ffmpeg.frame.too_large").increment();
                                }
                                inFrame = false;
                                frameBufferPos = 0;
                            }
                        }
                    }
                }

                // 流读取结束，触发重连
                if (running) {
                    log.info("[Session] 流读取结束，触发自动重连：{}", sessionId);
                    doReconnect();
                }

            } catch (Exception e) {
                if (running) {
                    log.error("[Session] 读取FFmpeg流异常，触发自动重连: {} - {}", sessionId, e.getMessage());
                    doReconnect();
                }
            }
        }

        log.info("[Session] 帧提取会话结束：{}", sessionId);
    }

    // ============================================
    // 内部重连逻辑
    // ============================================
    /**
     * 检查是否正在重连
     * <p>供外部（如 ProcessMonitorService）调用，判断是否需要跳过监控</p>
     *
     * @return true 表示正在执行重连流程
     */
    public boolean isReconnecting() {
        return localReconnecting.get();
    }

    /**
     * 执行自动重连（内部重连入口）
     * <p>
     * 重连流程：
     * 1. CAS 检查本地重连状态，防止重复进入
     * 2. 获取 Redis 分布式锁（多实例协调）
     * 3. 循环尝试重连，直到成功或达到最大次数
     * 4. 每次尝试：记录状态 -> 等待 -> 创建新进程 -> 验证
     * 5. 成功后发布 Redis 事件通知其他实例
     * </p>
     *
     * <p>【注意】此方法由 Session 主线程调用，不会与外部重连同时执行</p>
     */
    private void doReconnect() {
        // 检查会话是否还在运行
        if (!running) return;

        // 步骤1：本地 CAS 检查，减少 Redis 压力
        // 如果本地已有重连任务在执行，直接跳过
        if (!localReconnecting.compareAndSet(false, true)) {
            log.info("[Session] 本地已有重连任务进行中，跳过：{}", sessionId);
            return;
        }

        boolean lockAcquired = false;
        try {
            // 步骤2：尝试获取 Redis 分布式锁
            // 锁的持有时间为 LOCK_LEASE_TIME_SEC 秒
            lockAcquired = reconnectCoordinator.tryAcquireReconnectLock(
                sessionId, java.time.Duration.ofSeconds(LOCK_LEASE_TIME_SEC));

            if (!lockAcquired) {
                // 锁被其他实例持有，说明其他实例正在重连
                log.info("[Session] Redis 锁已被其他实例持有，跳过本次重连：{}", sessionId);
                // 检查其他实例的重连状态
                ReconnectCoordinatorService.ReconnectStatus status = reconnectCoordinator.getReconnectStatus(sessionId);
                if (status != null && status.isReconnecting()) {
                    log.info("[Session] 其他实例正在重连中：{}", sessionId);
                }
                return;
            }

            log.info("[Session] 成功获取 Redis 重连锁，开始重连流程：{}", sessionId);

            // 步骤3：检查是否需要延迟重连（避免频繁重连）
            if (reconnectCoordinator.shouldDelayReconnect(sessionId, RECONNECT_DELAY_SEC)) {
                log.info("[Session] 距离上次重连时间过短，等待 {} 秒后重试：{}", RECONNECT_DELAY_SEC, sessionId);
                Thread.sleep(RECONNECT_DELAY_SEC * 1000L);
            }

            // 步骤4：如果之前的重连曾经成功过，重置重连计数
            ReconnectCoordinatorService.ReconnectStatus lastStatus = reconnectCoordinator.getReconnectStatus(sessionId);
            if (lastStatus != null && lastStatus.isSuccess()) {
                reconnectCoordinator.resetReconnectAttempt(sessionId);
            }

            // 步骤5：循环尝试重连
            for (int attempt = 1; attempt <= MAX_RECONNECT_ATTEMPTS && running; attempt++) {
                // 记录重连尝试次数到 Redis
                int currentAttempt = reconnectCoordinator.incrementReconnectAttempt(sessionId);
                log.info("[Session] 开始自动重连，第{}次尝试（Redis记录第{}次）：{}",
                    attempt, currentAttempt, sessionId);

                // 记录重连状态为"进行中"
                reconnectCoordinator.recordReconnectStatus(sessionId,
                    ReconnectCoordinatorServiceImpl.STATUS_RECONNECTING, currentAttempt);
                reconnectCoordinator.recordLastReconnectTime(sessionId);

                // 发布重连开始事件（其他实例可以订阅并更新状态）
                reconnectCoordinator.publishReconnectEvent(sessionId,
                    ReconnectCoordinatorServiceImpl.EVENT_START);

                // 等待一段时间后重连（给网络恢复时间）
                if (running) {
                    Thread.sleep(RECONNECT_DELAY_SEC * 1000L);
                }

                // 检查会话是否被停止
                if (!running) {
                    return;
                }

                // 步骤6：执行实际的重连操作
                boolean success = ffmpegExecutor.reconnectSessionInternal(sessionId);

                if (success) {
                    // 等待一小段时间，确保新进程稳定
                    Thread.sleep(1000);

                    // 验证新进程是否存活
                    Process newProcess = this.process;
                    if (newProcess != null && newProcess.isAlive()) {
                        log.info("[Session] 自动重连成功：{}", sessionId);

                        // 记录成功状态
                        reconnectCoordinator.recordReconnectStatus(sessionId,
                            ReconnectCoordinatorServiceImpl.STATUS_SUCCESS, currentAttempt);
                        reconnectCoordinator.resetReconnectAttempt(sessionId);

                        // 发布重连成功事件
                        reconnectCoordinator.publishReconnectEvent(sessionId,
                            ReconnectCoordinatorServiceImpl.EVENT_SUCCESS);

                        meterRegistry.counter("ffmpeg.reconnect.success").increment();
                        return;  // 重连成功，退出方法
                    } else {
                        log.warn("[Session] 重连后进程启动成功但未收到帧：{}", sessionId);
                    }
                }

                // 重连失败
                reconnectCoordinator.recordReconnectStatus(sessionId,
                    ReconnectCoordinatorServiceImpl.STATUS_FAILED, currentAttempt);

                // 发布重连失败事件
                reconnectCoordinator.publishReconnectEvent(sessionId,
                    ReconnectCoordinatorServiceImpl.EVENT_FAILED);

                meterRegistry.counter("ffmpeg.reconnect.failed").increment();
                log.warn("[Session] 自动重连失败，将继续尝试：{}", sessionId);
            }

            // 达到最大重连次数，放弃
            log.error("[Session] 达到最大重连次数 {}，停止重连：{}", MAX_RECONNECT_ATTEMPTS, sessionId);
            meterRegistry.counter("ffmpeg.reconnect.exhausted").increment();

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.info("[Session] 重连被中断：{}", sessionId);
            reconnectCoordinator.recordReconnectStatus(sessionId,
                ReconnectCoordinatorServiceImpl.STATUS_FAILED, 0);
        } catch (Exception e) {
            log.error("[Session] 重连过程异常：{} - {}", sessionId, e.getMessage(), e);
            meterRegistry.counter("ffmpeg.reconnect.error").increment();
            reconnectCoordinator.recordReconnectStatus(sessionId,
                ReconnectCoordinatorServiceImpl.STATUS_FAILED, 0);
        } finally {
            // 释放 Redis 锁
            if (lockAcquired) {
                reconnectCoordinator.releaseReconnectLock(sessionId);
            }
            // 重置本地重连标志
            localReconnecting.set(false);
        }
    }

    // ============================================
    // 帧处理管道
    // ============================================
    /**
     * 将原始帧放入处理队列
     * <p>
     * 调用时机：从 FFmpeg 输出流解析出完整 JPEG 帧时
     * 后续处理：encodeWorkers 线程池会取出并封装为 FrameData
     * </p>
     *
     * @param frameData 原始 JPEG 帧数据
     */
    private void offerRawFrame(byte[] frameData) {
        if (!running) return;

        // 更新本地帧时间（用于健康检查判断无帧超时）
        lastFrameTime.set(System.currentTimeMillis());

        // 更新帧计数
        if (lastFrameCount == null) {
            // 防御性检查，理论上不会发生
        }
        lastFrameCount.incrementAndGet();

        // 放入队列（队列满时丢弃当前帧，避免延迟累积）
        if (!rawFrameQueue.offer(frameData)) {
            meterRegistry.counter("ffmpeg.frame.dropped").increment();
            log.debug("[Session] 帧队列已满({})，丢弃当前帧: {}", QUEUE_CAPACITY, sessionId);
        }
    }

    /**
     * 帧处理任务（编码工作线程执行）
     * <p>
     * 职责：
     * 1. 从 rawFrameQueue 取出原始帧
     * 2. 分配 frameId，封装为 FrameData
     * 3. 放入 pendingFrames（等待有序发送）
     * 4. 唤醒 sender 线程
     * 5. 定期清理过期帧
     * </p>
     *
     * <p>【关键】此线程在重连时保持运行，无需重启</p>
     */
    private void processFrameTask() {
        while (running) {
            try {
                // 从队列取出帧，50ms 超时
                byte[] frameData = rawFrameQueue.poll(50, TimeUnit.MILLISECONDS);
                if (frameData == null) continue;

                // 分配全局唯一的 frameId（线程安全）
                long frameId = nextFrameId();
                long timestamp = System.currentTimeMillis();

                // 封装为 FrameData
                FrameData frame = new FrameData(frameId, timestamp, frameData);
                pendingFrames.put(frameId, frame);

                // 唤醒有序发送线程
                sendLock.lock();
                try {
                    frameAvailable.signal();
                } finally {
                    sendLock.unlock();
                }

                // 定期清理过期帧（超过 2 秒未发送的帧）
                if (frameId % CLEANUP_INTERVAL == 0) {
                    cleanupExpiredFrames(timestamp);
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("[Session] 处理帧异常: {}", e.getMessage());
                meterRegistry.counter("ffmpeg.encode.error").increment();
            }
        }
    }

    /**
     * 有序发送任务（发送线程执行）
     * <p>
     * 职责：
     * 1. 按 frameId 顺序从 pendingFrames 取帧
     * 2. 调用 frameConsumer 发送帧
     * 3. 记录已发送帧的时间戳
     * 4. 控制缓存大小，防止内存溢出
     * </p>
     *
     * <p>【关键】此线程在重连时保持运行，无需重启</p>
     */
    private void orderedSendTask() {
        while (running) {
            sendLock.lock();
            try {
                // 等待下一个期望的帧序号出现，最多等 3 秒
                long waitStart = System.currentTimeMillis();
                while (running && !pendingFrames.containsKey(nextExpectedFrameId)) {
                    try {
                        frameAvailable.await(100, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    // 超时 3 秒后跳过缺失帧，避免永久卡住
                    if (System.currentTimeMillis() - waitStart > 3000) {
                        Long nextKey = pendingFrames.ceilingKey(nextExpectedFrameId);
                        if (nextKey != null) {
                            log.warn("[Session] 帧 {} 长时间未到达，跳到帧 {}: {}",
                                nextExpectedFrameId, nextKey, sessionId);
                            nextExpectedFrameId = nextKey;
                            meterRegistry.counter("ffmpeg.frame.skipped").increment();
                        }
                        break;
                    }
                }
                if (!running) break;

                // 按顺序取出并发送帧
                while (true) {
                    FrameData frame = pendingFrames.remove(nextExpectedFrameId);
                    if (frame == null) break;

                    long frameId = nextExpectedFrameId;
                    long timestamp = frame.getTimestamp();
                    byte[] frameData = frame.getRawData();

                    try {
                        // 调用消费者发送帧
                        frameConsumer.consume(frameId, frameData, timestamp,
                            sessionId, taskType, childrenType, streamId);
                        sentFrameTimestamps.put(frameId, timestamp);

                        meterRegistry.counter("ffmpeg.frames.processed").increment();
                    } catch (Exception e) {
                        log.error("[Session] 发送帧 {} 异常: {}", frameId, e.getMessage());
                        meterRegistry.counter("ffmpeg.consumer.error").increment();
                    }

                    nextExpectedFrameId++;
                }

                // 限制已发送帧时间戳缓存大小
                if (sentFrameTimestamps.size() > FRAME_BUFFER_MAX_SIZE) {
                    cleanupSentFrameTimestamps();
                }
            } finally {
                sendLock.unlock();
            }
        }
    }

    /**
     * 帧计数缓存（用于检测帧是否增长）
     * 【注意】此处缺少声明，需要添加
     */
    private final AtomicLong lastFrameCount = new AtomicLong(0);

    // ============================================
    // 健康检查
    // ============================================
    /**
     * 健康检查任务
     * <p>
     * 检查内容：
     * 1. 进程是否存活
     * 2. 是否有帧超时（NO_FRAME_TIMEOUT_SEC秒内没有新帧）
     * 3. 帧计数是否增长（连续多次检查帧计数不变则判定异常）
     * 4. 帧队列堆积情况（超过阈值触发警告或紧急处理）
     * 5. 待发送帧积压情况
     * </p>
     *
     * <p>【注意】如果检测到异常，只销毁进程，由主线程 run() 循环检测到后触发重连</p>
     */
    private void checkHealth() {
        if (!running) return;

        // 检查是否正在重连中（避免与重连冲突）
        if (localReconnecting.get()) {
            log.debug("[Session] 本地正在重连中，跳过健康检查：{}", sessionId);
            return;
        }

        // 检查 Redis 中的重连状态（其他实例可能正在重连）
        try {
            ReconnectCoordinatorService.ReconnectStatus redisStatus = reconnectCoordinator.getReconnectStatus(sessionId);
            if (redisStatus != null && redisStatus.isReconnecting()) {
                log.debug("[Session] Redis 显示正在重连中，跳过健康检查：{}", sessionId);
                return;
            }
        } catch (Exception e) {
            // Redis 访问失败，继续本地检查
            log.debug("[Session] Redis 状态检查失败，继续本地健康检查：{} - {}", sessionId, e.getMessage());
        }

        Process currentProcess = this.process;

        // 检查进程是否存活
        if (currentProcess == null || !currentProcess.isAlive()) {
            log.warn("[Session] 健康检查：进程已终止，等待主线程触发重连：{}", sessionId);
            // 注意：不直接触发重连，由主线程的 run() 循环检测并处理
            return;
        }

        // 获取帧计数（用于判断是否有新帧）
        long currentFrameCount = lastFrameCount.get();
        long previousFrameCount = lastHealthCheckFrameCount.get();
        lastHealthCheckFrameCount.set(currentFrameCount);

        // 计算无帧空闲时间
        long idleTime = System.currentTimeMillis() - lastFrameTime.get();

        // 检查1：无帧超时（更短的超时时间，更快检测冻结）
        if (idleTime > NO_FRAME_TIMEOUT_SEC * 1000) {
            log.warn("[Session] 健康检查：{}秒内未收到帧，销毁进程触发重连：{}", idleTime / 1000, sessionId);
            // 销毁进程，主线程会检测到并触发重连
            destroyCurrentProcess();
            return;
        }

        // 检查2：帧计数是否增长
        if (currentFrameCount == previousFrameCount && idleTime > HEALTH_CHECK_INTERVAL_SEC * 1000) {
            // 帧计数没有变化
            consecutiveNoFrameChecks++;
            log.warn("[Session] 健康检查：帧计数未变化({}), 连续检查次数: {}, 空闲: {}ms：{}",
                currentFrameCount, consecutiveNoFrameChecks, idleTime, sessionId);

            // 连续多次无帧变化，判定进程异常
            if (consecutiveNoFrameChecks >= MAX_CONSECUTIVE_NO_FRAME_CHECKS) {
                log.error("[Session] 健康检查：连续 {} 次检查帧计数未变化，判定进程异常，触发重连：{}",
                    consecutiveNoFrameChecks, sessionId);
                consecutiveNoFrameChecks = 0;
                destroyCurrentProcess();
                return;
            }
        } else {
            // 帧有变化或刚启动，重置计数
            consecutiveNoFrameChecks = 0;
        }

        // 检查3：帧队列堆积监控
        int queueSize = rawFrameQueue.size();
        if (queueSize > QUEUE_CRITICAL_THRESHOLD) {
            // 队列严重堆积，触发紧急处理
            log.error("[Session] 帧队列严重堆积({}/{}), 触发紧急处理：{}", queueSize, QUEUE_CAPACITY, sessionId);
            // 清空部分队列，防止内存溢出
            drainExcessFrames(queueSize - QUEUE_WARN_THRESHOLD);
        } else if (queueSize > QUEUE_WARN_THRESHOLD) {
            log.warn("[Session] 帧队列堆积警告({}/{}): {}", queueSize, QUEUE_CAPACITY, sessionId);
        }

        // 检查4：待发送帧积压
        int pendingSize = pendingFrames.size();
        if (pendingSize > FRAME_BUFFER_MAX_SIZE / 2) {
            log.warn("[Session] 待发送帧积压({}/{}): {}", pendingSize, FRAME_BUFFER_MAX_SIZE, sessionId);
        }

        log.debug("[Session] 健康检查通过，无帧时长={}ms，帧计数={}，队列={}，待发送={}：{}", 
            idleTime, currentFrameCount, queueSize, pendingSize, sessionId);
    }

    /**
     * 清空多余的帧（紧急处理）
     * <p>当队列严重堆积时，丢弃部分帧以防止内存溢出</p>
     *
     * @param count 需要丢弃的帧数
     */
    private void drainExcessFrames(int count) {
        if (count <= 0) return;
        
        int drained = 0;
        for (int i = 0; i < count && !rawFrameQueue.isEmpty(); i++) {
            if (rawFrameQueue.poll() != null) {
                drained++;
            }
        }
        
        log.warn("[Session] 紧急清理 {} 帧，队列已减轻压力：{}", drained, sessionId);
        meterRegistry.counter("ffmpeg.frame.emergency_drained").increment(drained);
    }

    // ============================================
    // 辅助方法
    // ============================================
    /**
     * 清理过期帧
     * <p>删除超过 10 秒未发送的帧，避免内存泄漏但不过早丢弃</p>
     *
     * @param currentTime 当前时间戳
     */
    private void cleanupExpiredFrames(long currentTime) {
        pendingFrames.entrySet().removeIf(entry -> {
            FrameData v = entry.getValue();
            return v != null && (currentTime - v.getTimestamp() > 10000);
        });
        sentFrameTimestamps.entrySet().removeIf(entry ->
            currentTime - entry.getValue() > 10000
        );
    }

    /**
     * 清理已发送帧时间戳缓存
     * <p>只保留最近的 FRAME_BUFFER_MAX_SIZE 条记录</p>
     */
    private void cleanupSentFrameTimestamps() {
        long threshold = nextExpectedFrameId - FRAME_BUFFER_MAX_SIZE / 2;
        if (threshold > 0) {
            sentFrameTimestamps.entrySet().removeIf(entry -> entry.getKey() < threshold);
        }
    }

    /**
     * 销毁当前 FFmpeg 进程
     * <p>先尝试正常销毁，2秒后强制销毁</p>
     */
    private void destroyCurrentProcess() {
        Process currentProcess = this.process;
        if (currentProcess != null && currentProcess.isAlive()) {
            try {
                currentProcess.destroy();
                if (!currentProcess.waitFor(2, TimeUnit.SECONDS)) {
                    currentProcess.destroyForcibly();
                    currentProcess.waitFor(1, TimeUnit.SECONDS);
                }
                log.debug("[Session] 已销毁旧进程：{}", sessionId);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                currentProcess.destroyForcibly();
            }
        }
        stderrRunning = false;  // 停止 stderr 消费者
    }

    /**
     * 启动心跳上报线程
     * <p>
     * 每 5 秒上报一次心跳到 Redis，确保进程状态可见。
     * 此方法捕获所有 Redis 异常，避免影响主流程。
     * </p>
     */
    private void startHeartbeatReporter() {
        heartbeatReporter.scheduleAtFixedRate(() -> {
            if (running && processMonitorService != null) {
                try {
                    // 上报心跳和帧计数
                    processMonitorService.reportHeartbeatWithFrameCount(
                        sessionId,
                        lastFrameCount.get(),
                        lastFrameTime.get()
                    );
                } catch (Exception e) {
                    // Redis 访问失败不影响主流程
                    log.debug("[Session] 心跳上报失败: {} - {}", sessionId, e.getMessage());
                }
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    /**
     * 启动 FFmpeg 进程标准错误流消费线程
     * <p>
     * FFmpeg 会输出调试信息到 stderr，如果不去消费，管道缓冲区满后会导致
     * FFmpeg 进程阻塞。此线程持续读取并丢弃 stderr 数据。
     * </p>
     */
    private void startStderrConsumer() {
        Process currentProcess = this.process;
        if (currentProcess == null) return;
        InputStream stderr = currentProcess.getErrorStream();
        if (stderr == null) return;

        stderrConsumer = new Thread(() -> {
            byte[] buffer = new byte[4096];
            try {
                while (stderrRunning && running) {
                    int read = stderr.read(buffer);
                    if (read == -1) break;
                }
            } catch (IOException e) {
                if (running) {
                    log.debug("[Session] stderr consumer ended for {}: {}", sessionId, e.getMessage());
                }
            }
        }, "stderr-consumer-" + sessionId);
        stderrConsumer.setDaemon(true);
        stderrConsumer.start();
    }

    // ============================================
    // 重连后更新方法
    // ============================================
    /**
     * 更新进程引用（供 FFmpegExecutor 重连后调用）
     * <p>
     * 此方法在以下时机被调用：
     * 1. 内部重连成功后（doReconnect -> reconnectSessionInternal -> updateProcess）
     * 2. 外部重连成功后（ProcessMonitorService -> triggerReconnect -> reconnectSessionInternal -> updateProcess）
     * </p>
     *
     * <p>处理内容：
     * 1. 更新进程引用
     * 2. 重置帧相关状态（避免误判）
     * 3. 重启 stderr 消费者
     * 4. 确保工作线程处于运行状态
     * 5. 销毁旧进程
     * </p>
     *
     * @param newProcess 新的 FFmpeg 进程
     */
    public void updateProcess(Process newProcess) {
        Process oldProcess = this.process;

        // 更新进程引用
        this.process = newProcess;

        // 重置帧相关状态
        lastFrameTime.set(System.currentTimeMillis());
        lastFrameCount.set(0);
        lastHealthCheckFrameCount.set(0);
        consecutiveNoFrameChecks = 0;

        // 重启 stderr 消费者
        stderrRunning = true;
        startStderrConsumer();

        log.info("[Session] 进程已更新，帧计数已重置：{}", sessionId);

        // 确保工作线程（processFrameTask 和 orderedSendTask）处于运行状态
        // 如果线程池已停止，重新创建并提交任务
        ensureWorkersRunning();

        // 【重要】重连成功后，重新关联任务以确保 SSE 连接正确
        // 这会调用 startOrEndTask 方法，重新建立 SSE 连接和任务关联
        //restartTaskConnection();

        // 销毁旧进程
        if (oldProcess != null && oldProcess.isAlive()) {
            oldProcess.destroyForcibly();
        }
    }

    /**
     * 重连成功后重新关联任务
     * <p>
     * 调用 TdCameraTaskService.startOrEndTask 方法，确保：
     * 1. SSE 连接正确建立
     * 2. 任务状态正确更新
     * 3. 帧数据能够正常发送
     * </p>
     */
    private void restartTaskConnection() {
        try {
            // 从数据库查询正在运行的任务
            TdCameraTask task = cameraTaskService.queryRunningTaskByCameraIdAndType(cameraId, taskType);
            if (task == null) {
                log.debug("[Session] 重连时未找到正在运行的任务：cameraId={}, taskType={}", cameraId, taskType);
                return;
            }

            log.info("[Session] 重连成功，重新关联任务：cameraTaskId={}, cameraId={}, taskType={}",
                    task.getCameraTaskId(), cameraId, taskType);

            // 构建任务BO，设置任务状态为开启（OK=1）
            TdCameraTaskBo taskBo = new TdCameraTaskBo();
            taskBo.setCameraTaskId(task.getCameraTaskId());
            taskBo.setCameraId(task.getCameraId());
            taskBo.setCameraUrl(task.getCameraUrl());
            taskBo.setTaskType(task.getTaskType());
            taskBo.setTaskChildrenType(task.getTaskChildrenType());
            taskBo.setTaskStatus(1);  // 1=开启
            taskBo.setRuleIds(task.getRuleIds());
            taskBo.setTaskRules(convertTaskRules(task.getTaskRules()));
            taskBo.setStreamId(task.getStreamId());

            // 调用 startOrEndTask 重新建立连接
            Result<?> result = cameraTaskService.startOrEndTask(taskBo);
            if (result != null && result.getCode() == 200) {
                log.info("[Session] 任务重新关联成功：{}", sessionId);
            } else {
                log.warn("[Session] 任务重新关联失败：{}，原因：{}",
                        sessionId, result != null ? result.getMessage() : "未知");
            }
        } catch (Exception e) {
            log.error("[Session] 任务重新关联异常：{}，错误：{}", sessionId, e.getMessage(), e);
        }
    }

    /**
     * 将 JSON 字符串转换为 TaskRules 列表
     *
     * @param taskRulesJson JSON 字符串
     * @return TaskRules 列表
     */
    private java.util.List<org.td.message.task.domain.TaskRules> convertTaskRules(String taskRulesJson) {
        if (taskRulesJson == null || taskRulesJson.isEmpty()) {
            return null;
        }
        try {
            return com.alibaba.fastjson2.JSON.parseArray(taskRulesJson,
                    org.td.message.task.domain.TaskRules.class);
        } catch (Exception e) {
            log.warn("[Session] 解析 taskRules 失败：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 确保工作线程处于运行状态
     * <p>
     * 检查 encodeWorkers 和 senderExecutor 线程池状态，
     * 如果已 shutdown 或 terminated，则重新创建并提交任务。
     * </p>
     *
     * <p>【重要】processFrameTask 和 orderedSendTask 在重连时应该保持运行，
     * 此方法用于处理意外情况（如线程池被错误关闭）</p>
     */
    private void ensureWorkersRunning() {
        // 检查编码工作线程池
        if (encodeWorkers.isShutdown() || encodeWorkers.isTerminated()) {
            log.warn("[Session] encodeWorkers 线程池已停止，重新创建：{}", sessionId);
            ExecutorService oldPool = this.encodeWorkers;
            ExecutorService newPool = Executors.newFixedThreadPool(ENCODE_THREADS, r -> {
                Thread t = new Thread(r);
                t.setName("encode-worker-" + sessionId + "-" + t.getId());
                t.setDaemon(true);
                return t;
            });
            this.encodeWorkers = newPool;
            // 重新提交任务
            for (int i = 0; i < ENCODE_THREADS; i++) {
                newPool.submit(this::processFrameTask);
            }
            // 关闭旧线程池
            oldPool.shutdownNow();
        }

        // 检查发送执行器
        if (senderExecutor.isShutdown() || senderExecutor.isTerminated()) {
            log.warn("[Session] senderExecutor 线程池已停止，重新创建：{}", sessionId);
            ExecutorService oldPool = this.senderExecutor;
            ExecutorService newPool = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r);
                t.setName("sender-" + sessionId);
                t.setDaemon(true);
                return t;
            });
            this.senderExecutor = newPool;
            // 重新提交任务
            newPool.submit(this::orderedSendTask);
            // 关闭旧线程池
            oldPool.shutdownNow();
        }
    }

    /**
     * 删除指定 frameId 之前的所有帧缓存
     * <p>用于清理历史数据，避免内存泄漏</p>
     *
     * @param frameId 分界帧序号
     */
    public void deleteFrameBuffer(Long frameId) {
        sentFrameTimestamps.entrySet().removeIf(entry -> entry.getKey() < frameId);
        pendingFrames.entrySet().removeIf(entry -> entry.getKey() < frameId);
    }

    /**
     * 停止会话
     * <p>
     * 停止所有工作线程，销毁进程，清理资源。
     * 此方法会等待线程安全停止，最长等待 2 秒。
     * </p>
     */
    public void stop() {
        log.info("[Session] 开始停止会话：{}", sessionId);
        running = false;
        stderrRunning = false;

        // 关闭所有线程池
        healthChecker.shutdownNow();
        heartbeatReporter.shutdownNow();
        encodeWorkers.shutdownNow();
        senderExecutor.shutdownNow();

        // 等待线程池终止
        try {
            healthChecker.awaitTermination(1, TimeUnit.SECONDS);
            heartbeatReporter.awaitTermination(1, TimeUnit.SECONDS);
            encodeWorkers.awaitTermination(2, TimeUnit.SECONDS);
            senderExecutor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // 销毁进程
        destroyCurrentProcess();

        // 清空队列和缓存
        rawFrameQueue.clear();
        pendingFrames.clear();
        sentFrameTimestamps.clear();

        // 清理 Redis 中的重连数据
        reconnectCoordinator.cleanupReconnectData(sessionId);

        // 清理监控状态
        if (processMonitorService != null) {
            processMonitorService.cleanupSession(sessionId);
        }

        log.info("[Session] 会话已停止：{}", sessionId);
    }
}
