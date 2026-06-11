package org.td.message.ffmpeg.config;

import lombok.Builder;
import lombok.Data;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 高质量剪裁配置类
 * @since : 2025-09-27
 */
@Data
@Builder
public class HighQualityConfig {

    // 剪裁配置
    @Builder.Default
    private boolean enableCrop = true;

    @Builder.Default
    private double cropRatio = 0.9; // 使用较小的剪裁比例保持更多内容

    // 缩放配置
    @Builder.Default
    private boolean enableResize = false;

    private Integer targetWidth;
    private Integer targetHeight;

    // 质量增强配置
    @Builder.Default
    private boolean enableSharpening = true;

    @Builder.Default
    private int sharpnessLevel = 2; // 1-3: 轻度到强度

    @Builder.Default
    private boolean enableSuperResolution = false;

    @Builder.Default
    private float upscaleFactor = 1.5f;

    // 输出配置
    @Builder.Default
    private String outputFormat = "JPEG";

    @Builder.Default
    private float outputQuality = 0.95f; // 高质量压缩

    public boolean hasTargetSize() {
        return targetWidth != null && targetHeight != null;
    }
}
