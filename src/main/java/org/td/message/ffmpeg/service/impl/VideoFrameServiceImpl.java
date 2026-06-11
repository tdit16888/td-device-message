package org.td.message.ffmpeg.service.impl;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.td.message.ffmpeg.config.FFmpegExecutor;
import org.td.message.ffmpeg.dto.SessionInfo;
import org.td.message.ffmpeg.exception.FrameExtractionSession;
import org.td.message.ffmpeg.service.FrameConsumerService;
import org.td.message.ffmpeg.service.VideoFrameService;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 视频帧提取服务
 */
@Service
@Slf4j
public class VideoFrameServiceImpl implements VideoFrameService {

    private final FFmpegExecutor ffmpegExecutor;
    private final FrameConsumerService frameConsumer;
    private final MeterRegistry meterRegistry;

    public VideoFrameServiceImpl(FFmpegExecutor ffmpegExecutor,
                                  FrameConsumerService frameConsumer,
                                  MeterRegistry meterRegistry) {
        this.ffmpegExecutor = ffmpegExecutor;
        this.frameConsumer = frameConsumer;
        this.meterRegistry = meterRegistry;
    }

    /**
     * 开始从视频流提取帧
     */
    @Override
    public String startFrameExtraction(String streamUrl, String sessionId,
                                       Integer taskType, String childrenType, String streamId) {
        // 验证流是否可访问（最多等待20秒）
        int maxAttempts = 2;
        for (int i = 0; i < maxAttempts; i++) {
            if (ffmpegExecutor.validateStream(streamUrl)) {
                break;
            }
            if (i < maxAttempts - 1) {
                log.info("[{}] 等待流可用, attempt={}", sessionId, i + 1);
                try {
                    TimeUnit.SECONDS.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }

        if (!ffmpegExecutor.validateStream(streamUrl)) {
            log.warn("[{}] 流验证失败: {}", sessionId, streamUrl);
            return null;
        }

        // 启动会话
        FrameExtractionSession session = ffmpegExecutor.startFrameExtraction(
            streamUrl, sessionId, frameConsumer, taskType, childrenType, streamId);

        if (session == null) {
            log.error("[{}] 启动会话失败", sessionId);
            return null;
        }

        log.info("[{}] 会话启动成功", sessionId);
        return session.getSessionId();
    }

    /**
     * 停止帧提取
     */
    @Override
    public boolean stopFrameExtraction(String sessionId) {
        log.info("[{}] 停止帧提取", sessionId);
        ffmpegExecutor.stopFrameExtraction(sessionId);
        return true;
    }

    /**
     * 重新连接会话（外部触发，一般不需要，会话会自动重连）
     */
    @Override
    public boolean reconnectSession(String sessionId) {
        log.info("[{}] 外部触发重连", sessionId);
        // 会话会自动重连，这里只需要确保会话存在
        FrameExtractionSession session = ffmpegExecutor.getSession(sessionId);
        return session != null;
    }

    /**
     * 获取帧时间戳
     */
    @Override
    public String getSession(String sessionId, Long frameId) {
        FrameExtractionSession session = ffmpegExecutor.getSession(sessionId);
        if (session == null) {
            return null;
        }
        Long timestamp = session.getSentFrameTimestamps().get(frameId);
        return timestamp == null ? null : timestamp.toString();
    }

    /**
     * 获取所有活跃会话
     */
    @Override
    public List<SessionInfo> getActiveSessions() {
        return ffmpegExecutor.getActiveSessionIds().stream()
            .map(sessionId -> {
                FrameExtractionSession session = ffmpegExecutor.getSession(sessionId);
                if (session != null) {
                    return new SessionInfo(
                        session.getSessionId(),
                        session.getStreamUrl(),
                        true
                    );
                }
                return null;
            })
            .filter(s -> s != null)
            .collect(Collectors.toList());
    }
}
