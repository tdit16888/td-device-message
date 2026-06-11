package org.td.message.ffmpeg.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.td.message.common.enums.FunctionType;
import org.td.message.ffmpeg.service.FrameConsumerService;
import org.td.message.util.RedisUtils;
import org.td.message.webclient.domain.VideoFrame;
import org.td.message.webclient.sse.service.SseClientService;
import org.td.message.websocket.handler.WebSocketServer;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 视频帧消费实现层
 * @since : 2025-08-28
 *
 * <p>
 * 优化说明：
 * 1. 动态帧采样：根据系统负载自动调整采样率
 * 2. 背压控制：限制并发发送数量，避免过载
 * 3. 优先级队列：人脸识别帧优先处理
 * 4. 批量发送：减少网络开销
 * </p>
 */
@Service
@Slf4j
public class FrameConsumerServiceImpl implements FrameConsumerService {

    /**
     * 帧发送时间 Redis Key 前缀
     * <p>Key格式: ffmpeg:frame:sendtime:{sessionId}</p>
     */
    private static final String FRAME_SEND_TIME_KEY_PREFIX = "ffmpeg:frame:sendtime:";

    private final String outputDirectory;
    private final SseClientService sseClientService;
    private final WebSocketServer webSocketServer;

    /** 异步发送执行器（更多线程处理高并发） */
    private final ExecutorService asyncExecutor;

    /** 背压信号量：限制最大并发发送数 */
    private final Semaphore sendSemaphore;

    /** 每个会话的帧跳过计数器：sessionId -> 当前帧索引 */
    private final ConcurrentHashMap<String, AtomicLong> frameSkipCounters = new ConcurrentHashMap<>();

    /** 每个会话的延迟帧计数（用于动态调整采样率） */
    private final ConcurrentHashMap<String, AtomicLong> delayedFrameCounters = new ConcurrentHashMap<>();

    /** 系统级帧发送计数器（用于监控） */
    private final AtomicLong totalFramesProcessed = new AtomicLong(0);
    private final AtomicLong totalFramesDropped = new AtomicLong(0);
    private final AtomicLong totalFramesSent = new AtomicLong(0);

    /** 采样间隔调整周期（帧数） */
    private static final int ADJUSTMENT_INTERVAL = 100;

    /** 最小采样间隔（每帧都发送） */
    private static final int MIN_FRAME_SKIP = 1;

    /** 最大采样间隔 */
    private static final int MAX_FRAME_SKIP = 10;

    /** 延迟阈值（毫秒），超过此值触发采样率调整 */
    private static final long LATENCY_THRESHOLD_MS = 500;

    /** 每个会话的动态采样率 */
    private final ConcurrentHashMap<String, AtomicInteger> dynamicFrameSkips = new ConcurrentHashMap<>();

    /** 上次调整时间（用于限流） */
    private final ConcurrentHashMap<String, AtomicLong> lastAdjustTime = new ConcurrentHashMap<>();

    public FrameConsumerServiceImpl(@Value("${frame.output.directory:D:/video}") String outputDirectory,
                                    SseClientService sseClientService,
                                    WebSocketServer webSocketServer) {
        this.outputDirectory = outputDirectory;
        this.sseClientService = sseClientService;
        this.webSocketServer = webSocketServer;

        // 增加线程池大小，支持更多并发连接
        this.asyncExecutor = Executors.newFixedThreadPool(32, r -> {
            Thread t = new Thread(r);
            t.setName("frame-sender-" + System.identityHashCode(this) + "-" + t.getId());
            t.setDaemon(true);
            return t;
        });

        // 背压控制：最多同时发送16帧，避免网络和识别服务过载
        this.sendSemaphore = new Semaphore(16);

        createOutputDirectory();
    }

    private void createOutputDirectory() {
        File dir = new File(outputDirectory);
        if (!dir.exists() && !dir.mkdirs()) {
            log.warn("无法创建输出目录：{}", outputDirectory);
        }
    }

    @Override
    public void consume(Long frameId,byte[] frameData, long timestamp,
                        String sessionId, Integer taskType,
                        String childrenType,String streamId) {
        FunctionType functionType = FunctionType.getType(taskType);
        switch (functionType) {
            case FACE_RECOGNITION:
                //处理帧，人脸识别
                faceRecognition(frameId, frameData, timestamp, sessionId);
                break;
            case FACE_DETECTION:
                //处理帧,目标检测
                faceDetection(frameId, frameData, timestamp, sessionId, streamId);
                break;
        }
        // Redis记录帧发送时间（用于重连判断：长时间不发帧则触发重连）
        recordFrameSendTime(sessionId);
    }

    /**
     * Redis记录帧发送时间
     * <p>Key格式: ffmpeg:frame:sendtime:{sessionId}</p>
     * <p>Value: 最后发送帧的时间戳（毫秒）</p>
     * <p>TTL: 5分钟（无帧发送时自动过期）</p>
     *
     * @param sessionId 会话ID
     */
    private void recordFrameSendTime(String sessionId) {
        try {
            String key = FRAME_SEND_TIME_KEY_PREFIX + sessionId;
            RedisUtils.setCacheObject(key, System.currentTimeMillis(), Duration.ofMinutes(5));
            log.debug("[{}] 记录帧发送时间: {}", sessionId, System.currentTimeMillis());
        } catch (Exception e) {
            log.warn("[{}] 记录帧发送时间失败: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 获取帧发送间隔（秒）
     * <p>用于判断是否长时间没有帧输出</p>
     *
     * @param sessionId 会话ID
     * @return 上次发送帧到现在的时间间隔（秒），如果无记录返回null
     */
    @Override
    public Long getFrameSendInterval(String sessionId) {
        try {
            String key = FRAME_SEND_TIME_KEY_PREFIX + sessionId;
            Object value = RedisUtils.getCacheObject(key);
            if (value != null) {
                long lastSendTime = Long.parseLong(value.toString());
                return (System.currentTimeMillis() - lastSendTime) / 1000;
            }
        } catch (Exception e) {
            log.warn("[{}] 获取帧发送间隔失败: {}", sessionId, e.getMessage());
        }
        return null;
    }

    private void faceDetection(Long frameId, byte[] frameData, long timestamp,
                               String sessionId, String streamId) {
        VideoFrame videoFrame = VideoFrame.builder()
            .url("/api/v1/streams/"+streamId+"/frame")
            .sourceId(sessionId)
            .mode("detection")
            .frameId(frameId)
            .timestamp(String.valueOf(timestamp))
            .frameData(frameData)
            .streamId(streamId)
            .build();

        submitFrameSendTask(() -> {
            try {
                sseClientService.sendDetectionVideoFrames(videoFrame);
            } catch (Exception e) {
                log.error("目标检测帧发送失败，session: {}, frameId: {}",
                    sessionId, frameId, e);
            }
        }, sessionId);

        // WebSocket发送不受背压限制，保证实时预览
        webSocketServer.sendBinaryMessage(sessionId, frameData);
    }

    private void faceRecognition(Long frameId, byte[] frameData, long timestamp, String sessionId) {
        totalFramesProcessed.incrementAndGet();

        // 获取当前动态采样率
        int frameSkip = getDynamicFrameSkip(sessionId);
        AtomicLong counter = frameSkipCounters.computeIfAbsent(sessionId, k -> new AtomicLong(0));
        long current = counter.incrementAndGet();

        // 检查是否需要发送此帧到识别API
        boolean shouldSendToApi = (current % frameSkip == 0);

        // 始终发送到WebSocket预览（不受采样影响）
        webSocketServer.sendBinaryMessage(sessionId, frameData);

        // 如果不需要发送到API，直接返回
        if (!shouldSendToApi) {
            return;
        }

        VideoFrame videoFrame = VideoFrame.builder()
            .url("/api/v1/ingest/frames")
            .sourceId(sessionId)
            .mode("recognition")
            .frameId(frameId)
            .timestamp(String.valueOf(timestamp))
            .frameData(frameData)
            .useLiveness(true)
            .use_person_detection(true)
            .build();

        final long frameStartTime = System.currentTimeMillis();

        submitFrameSendTask(() -> {
            try {
                sseClientService.sendVideoFrames(videoFrame);
                totalFramesSent.incrementAndGet();

                // 计算延迟并调整采样率
                long latency = System.currentTimeMillis() - frameStartTime;
                adjustFrameSkip(sessionId, latency);
            } catch (Exception e) {
                totalFramesDropped.incrementAndGet();
                log.error("发送失败，session: {}, frameId: {}", sessionId, frameId, e);

                // 发送失败时增加采样间隔，减轻服务器压力
                increaseFrameSkip(sessionId);
            }
        }, sessionId);
    }

    /**
     * 提交帧发送任务（带背压控制）
     */
    private void submitFrameSendTask(Runnable task, String sessionId) {
        asyncExecutor.submit(() -> {
            try {
                // 尝试获取信号量，如果超过1秒无法获取则丢弃此帧
                boolean acquired = sendSemaphore.tryAcquire(1, TimeUnit.SECONDS);
                if (!acquired) {
                    totalFramesDropped.incrementAndGet();
                    log.warn("[{}] 背压控制：帧发送队列已满，丢弃帧", sessionId);
                    return;
                }

                try {
                    task.run();
                } finally {
                    sendSemaphore.release();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                totalFramesDropped.incrementAndGet();
                log.warn("[{}] 帧发送任务被中断", sessionId);
            }
        });
    }

    /**
     * 获取动态采样间隔
     */
    private int getDynamicFrameSkip(String sessionId) {
        return dynamicFrameSkips.computeIfAbsent(sessionId, k -> new AtomicInteger(2)).get();
    }

    /**
     * 根据延迟调整采样率
     */
    private void adjustFrameSkip(String sessionId, long latencyMs) {
        AtomicInteger frameSkip = dynamicFrameSkips.computeIfAbsent(sessionId, k -> new AtomicInteger(2));
        AtomicLong lastAdjust = lastAdjustTime.computeIfAbsent(sessionId, k -> new AtomicLong(0));
        long now = System.currentTimeMillis();

        // 限制调整频率（每5秒最多调整一次）
        if (now - lastAdjust.get() < 5000) {
            return;
        }

        synchronized (frameSkip) {
            int current = frameSkip.get();

            if (latencyMs > LATENCY_THRESHOLD_MS) {
                // 延迟过高，增加采样间隔
                int newSkip = Math.min(current + 1, MAX_FRAME_SKIP);
                if (newSkip != current) {
                    frameSkip.set(newSkip);
                    log.info("[{}] 延迟过高({}ms)，提高采样间隔: {} -> {}",
                        sessionId, latencyMs, current, newSkip);
                }
            } else if (latencyMs < LATENCY_THRESHOLD_MS / 2) {
                // 延迟正常，降低采样间隔（提高识别频率）
                int newSkip = Math.max(current - 1, MIN_FRAME_SKIP);
                if (newSkip != current) {
                    frameSkip.set(newSkip);
                    log.info("[{}] 延迟正常({}ms)，降低采样间隔: {} -> {}",
                        sessionId, latencyMs, current, newSkip);
                }
            }

            lastAdjust.set(now);
        }
    }

    /**
     * 增加采样间隔（发送失败时调用）
     */
    private void increaseFrameSkip(String sessionId) {
        AtomicInteger frameSkip = dynamicFrameSkips.computeIfAbsent(sessionId, k -> new AtomicInteger(2));
        synchronized (frameSkip) {
            int current = frameSkip.get();
            int newSkip = Math.min(current + 2, MAX_FRAME_SKIP);
            if (newSkip != current) {
                frameSkip.set(newSkip);
                log.warn("[{}] 发送失败，快速提高采样间隔: {} -> {}", sessionId, current, newSkip);
            }
        }
    }

    /**
     * 将图像数据按目标宽度缩放，保持宽高比
     * @param originalFrameData 原始图像数据
     * @param targetWidth 目标宽度
     * @return 缩放后的图像数据
     */
    private byte[] resizeFrameData(byte[] originalFrameData, int targetWidth) {
        try {
            ByteArrayInputStream bis = new ByteArrayInputStream(originalFrameData);
            BufferedImage originalImage = ImageIO.read(bis);

            if (originalImage == null) {
                log.warn("无法读取图像数据");
                return originalFrameData;
            }

            int originalWidth = originalImage.getWidth();
            int originalHeight = originalImage.getHeight();
            List<Integer> original = List.of(originalHeight, originalWidth);
            double hegiht = (double) original.stream().max(Integer::compareTo).get() /original.stream().min(Integer::compareTo).get();
            // 计算新高度，保持宽高比
            int newHeight = (int) Math.round(hegiht*targetWidth);

            // 创建缩放后的图像
            BufferedImage resizedImage = new BufferedImage(targetWidth, newHeight, originalImage.getType());
            Graphics2D g2d = resizedImage.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.drawImage(originalImage.getScaledInstance(targetWidth, newHeight, Image.SCALE_SMOOTH), 0, 0, null);
            g2d.dispose();

            // 将缩放后的图像转回字节数组
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(resizedImage, "jpg", baos);
            return baos.toByteArray();
        } catch (IOException e) {
            log.error("图像缩放失败", e);
            return originalFrameData; // 返回原始数据
        }
    }

    @Override
    public void cleanVideoSource(String sourceId) {
        // 清理跳帧计数器
        frameSkipCounters.remove(sourceId);
        // 清理动态采样率缓存
        dynamicFrameSkips.remove(sourceId);
        // 清理延迟帧计数器
        delayedFrameCounters.remove(sourceId);
        // 清理调整时间记录
        lastAdjustTime.remove(sourceId);
        sseClientService.cleanVideoSource(sourceId);
    }

    /**
     * 获取帧处理统计信息
     */
    public long[] getStatistics() {
        return new long[] {
            totalFramesProcessed.get(),
            totalFramesSent.get(),
            totalFramesDropped.get()
        };
    }
}
