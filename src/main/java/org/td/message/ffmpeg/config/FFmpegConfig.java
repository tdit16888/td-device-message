package org.td.message.ffmpeg.config;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.td.message.ffmpeg.exception.ReconnectStrategy;
import org.td.message.ffmpeg.monitor.ProcessMonitorService;
import org.td.message.ffmpeg.service.ReconnectCoordinatorService;
import org.td.message.task.service.TdCameraTaskService;
import org.td.message.webclient.sse.service.SseClientService;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : ffmpeg配置类
 * @since : 2025-08-28
 */
@Slf4j
@Configuration
@ConfigurationProperties(prefix = "ffmpeg")
@Data
public class FFmpegConfig {

    /**
     * FFmpeg 可执行文件路径（可选，不配置则自动检测）
     */
    private String path;

    /**
     * FFprobe 可执行文件路径（可选，不配置则自动检测）
     */
    private String ffprobePath;

    /**
     * 执行超时时间（毫秒）
     */
    private int timeout = 50000;

    /**
     * 帧队列大小
     */
    private int frameQueueSize = 1000;

    /**
     * 处理线程数
     */
    private int processingThreads = 4;

    /**
     * 实际使用的 FFmpeg 路径（初始化后设置）
     */
    private String resolvedFfmpegPath;

    /**
     * 实际使用的 FFprobe 路径（初始化后设置）
     */
    private String resolvedFfprobePath;

    /**
     * 是否使用 JavaCPP 绑定
     */
    private boolean usingJavacpp = false;

    @PostConstruct
    public void init() {
        log.info("正在初始化 FFmpeg 配置...");
        log.info("操作系统: {}", FFmpegLocator.getOsInfo());

        try {
            // 自动定位 FFmpeg
            this.resolvedFfmpegPath = FFmpegLocator.locateFfmpeg(path);
            this.usingJavacpp = FFmpegLocator.isJavacppBinding(resolvedFfmpegPath);

            // 自动定位 FFprobe
            this.resolvedFfprobePath = FFmpegLocator.locateFfprobe(ffprobePath);

            // 获取版本信息
            String version = FFmpegLocator.getFfmpegVersion(resolvedFfmpegPath);
            log.info("FFmpeg 初始化成功 - 路径: {}, 版本: {}", resolvedFfmpegPath, version);

            if (resolvedFfprobePath != null) {
                log.info("FFprobe 路径: {}", resolvedFfprobePath);
            }

            if (usingJavacpp) {
                log.info("使用 JavaCPP 绑定模式，无需系统安装 FFmpeg");
            }
        } catch (Exception e) {
            log.error("FFmpeg 初始化失败: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * 获取有效的 FFmpeg 路径
     */
    public String getEffectiveFfmpegPath() {
        return resolvedFfmpegPath;
    }

    /**
     * 获取有效的 FFprobe 路径
     */
    public String getEffectiveFfprobePath() {
        return resolvedFfprobePath;
    }

    /**
     * 检查 FFprobe 是否可用
     */
    public boolean hasFfprobe() {
        return StringUtils.hasText(resolvedFfprobePath);
    }

    @Bean
    @ConditionalOnMissingBean
    public FFmpegExecutor ffmpegExecutor(MeterRegistry meterRegistry,
                                         ReconnectStrategy reconnectStrategy,
                                         SseClientService sseClientService,
                                         ReconnectCoordinatorService reconnectCoordinator,
                                         ProcessMonitorService processMonitorService,
                                         TdCameraTaskService tdCameraTaskService) {
        return new FFmpegExecutor(this, meterRegistry, reconnectStrategy,
            sseClientService, reconnectCoordinator,processMonitorService, tdCameraTaskService);
    }
}

