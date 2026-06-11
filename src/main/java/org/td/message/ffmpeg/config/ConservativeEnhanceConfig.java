package org.td.message.ffmpeg.config;

import lombok.Builder;
import lombok.Data;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 小目标增强
 * @since : 2025-09-27
 */
@Data
@Builder
public class ConservativeEnhanceConfig {

    // 增强强度配置（都非常保守）
    @Builder.Default
    private boolean enableMildSharpening = true;

    @Builder.Default
    private float sharpeningStrength = 0.3f; // 很弱的锐化

    @Builder.Default
    private boolean enableSmartContrast = true;

    @Builder.Default
    private float contrastAdjustStrength = 0.2f; // 很弱的对比度调整

    @Builder.Default
    private boolean enableDetailPreservation = true;

    // 质量保护配置
    @Builder.Default
    private float minSharpnessRatio = 0.95f; // 锐度下降不超过5%

    @Builder.Default
    private float maxNoiseIncrease = 1.2f;   // 噪声增加不超过20%

    // 输出配置
    @Builder.Default
    private float outputQuality = 0.95f;     // 高质量输出
}
