package org.td.message.ffmpeg.exception;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.service.VideoFrameService;
/**
 * 自定义监控指标
 */
@Component
public class FrameExtractionMetrics {
    private final MeterRegistry meterRegistry;
    private final VideoFrameService videoFrameService;

    public FrameExtractionMetrics(MeterRegistry meterRegistry, VideoFrameService videoFrameService) {
        this.meterRegistry = meterRegistry;
        this.videoFrameService = videoFrameService;

        // 注册活跃会话数指标
        Gauge.builder("ffmpeg.sessions.active", videoFrameService,
                service -> service.getActiveSessions().size())
            .description("活动帧提取会话数")
            .register(meterRegistry);
    }
}
