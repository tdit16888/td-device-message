package org.td.message.ffmpeg.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 图片剪裁配置类
 * @since : 2025-09-26
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ImageProcessConfig {

    // 原始尺寸信息
    private Integer originalWidth;
    private Integer originalHeight;

    // 基础配置
    @Builder.Default
    private boolean enableCrop = true;

    @Builder.Default
    private boolean enableEnhancement = true;

    @Builder.Default
    private boolean enhanceSmallTargets = true;

    @Builder.Default
    private boolean resizeEnabled = false; // 默认不调整尺寸

    // 尺寸配置
    @Builder.Default
    private double cropRatio = 0.8;

    // 目标尺寸（可选，如果设置为null则保持原始尺寸）
    private Integer targetWidth;
    private Integer targetHeight;

    // 增强配置
    @Builder.Default
    private boolean contrastEnhancement = true;

    @Builder.Default
    private boolean sharpening = true;

    @Builder.Default
    private boolean histogramEqualization = true;

    @Builder.Default
    private float contrastFactor = 1.2f;

    @Builder.Default
    private float blendAlpha = 0.7f;

    // 输出配置
    @Builder.Default
    private String outputFormat = "JPEG";

    @Builder.Default
    private float outputQuality = 0.9f;

    /**
     * 是否设置了目标尺寸
     */
    public boolean hasTargetSize() {
        return targetWidth != null && targetHeight != null;
    }

    /**
     * 获取有效宽度（优先使用目标尺寸，否则使用原始尺寸）
     */
    public int getEffectiveWidth() {
        return hasTargetSize() ? targetWidth :
            (originalWidth != null ? originalWidth : 640);
    }

    /**
     * 获取有效高度（优先使用目标尺寸，否则使用原始尺寸）
     */
    public int getEffectiveHeight() {
        return hasTargetSize() ? targetHeight :
            (originalHeight != null ? originalHeight : 480);
    }
}

