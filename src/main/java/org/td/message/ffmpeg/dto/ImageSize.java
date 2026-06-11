package org.td.message.ffmpeg.dto;

import lombok.Builder;
import lombok.Data;


/**
 * 图像尺寸信息类
 */
@Data
@Builder
public class ImageSize {
    private int width;
    private int height;
    private boolean isBase64;
}
