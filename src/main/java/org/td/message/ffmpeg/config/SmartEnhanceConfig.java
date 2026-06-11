package org.td.message.ffmpeg.config;

import lombok.Builder;
import lombok.Data;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 图片增强配置类
 * @since : 2025-09-27
 */
@Data
@Builder
public class SmartEnhanceConfig {
    @Builder.Default
    private float baseSharpness = 0.5f;

    @Builder.Default
    private float sharpnessRadius = 0.8f;

    @Builder.Default
    private int targetThreshold = 50;

    @Builder.Default
    private float outputQuality = 0.95f;
}
