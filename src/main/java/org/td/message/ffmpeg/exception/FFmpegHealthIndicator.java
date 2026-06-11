package org.td.message.ffmpeg.exception;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.config.FFmpegConfig;
import org.td.message.ffmpeg.config.FFmpegExecutor;
import org.td.message.ffmpeg.service.VideoFrameService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : ffmpeg监控健康检查
 * @since : 2025-08-28
 */
@Component
@RequiredArgsConstructor
public class FFmpegHealthIndicator implements HealthIndicator {

    private final VideoFrameService videoFrameService;

    private final FFmpegConfig ffmpegConfig;

    @Override
    public Health health() {
        try {
            // 检查FFmpeg是否可用
            Process process = Runtime.getRuntime().exec(ffmpegConfig.getPath() +" -version");
            int exitCode = process.waitFor();

            Map<String, Object> details = new HashMap<>();
            details.put("version", getFFmpegVersion(process));
            details.put("activeSessions", videoFrameService.getActiveSessions().size());

            if (exitCode == 0) {
                return Health.up().withDetails(details).build();
            } else {
                return Health.down().withDetail("error", "FFmpeg 不可用").build();
            }
        } catch (Exception e) {
            return Health.down(e).build();
        }
    }

    private String getFFmpegVersion(Process process) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            return reader.lines().findFirst().orElse("unknown");
        }
    }

}

