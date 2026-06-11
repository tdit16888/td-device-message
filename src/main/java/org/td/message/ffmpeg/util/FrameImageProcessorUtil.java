package org.td.message.ffmpeg.util;

import lombok.extern.slf4j.Slf4j;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Base64;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 对于视频帧的剪裁，增强小目标的识别
 * @since : 2025-09-26
 */
@Slf4j
public class FrameImageProcessorUtil {
    /**
     * 预处理帧数据以增强小目标识别
     * @param frameData 原始帧数据
     * @return 处理后的帧数据
     */
    public static byte[] preprocessFrameForSmallObjects(byte[] frameData) {
        try {
            // 将字节数组转换为BufferedImage
            ByteArrayInputStream bis = new ByteArrayInputStream(frameData);
            BufferedImage originalImage = ImageIO.read(bis);

            // 图像增强：调整对比度和亮度
            //BufferedImage enhancedImage = enhanceImage(originalImage);
            BufferedImage bufferedImage = scaleImage(originalImage, 5f);

            // 将处理后的图像转换回字节数组
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(bufferedImage, "jpg", bos);
            return bos.toByteArray();
        } catch (IOException e) {
            log.error("图像预处理失败", e);
            return frameData; // 处理失败时返回原始数据
        }
    }

    /**
     * 图像增强处理 - 调整对比度和亮度来突出小目标特征
     * @param image 原始图像
     * @return 增强后的图像
     */
    public static BufferedImage enhanceImage(BufferedImage image) {
        // 创建增强后的图像
        BufferedImage enhanced = new BufferedImage(
            image.getWidth(),
            image.getHeight(),
            image.getType()
        );

        // 调整对比度和亮度参数
        float contrast = 1.3f;   // 对比度增强
        float brightness = 15f;  // 亮度调整

        // 对每个像素进行处理
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);

                int alpha = (rgb >> 24) & 0xFF;
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;

                // 应用对比度和亮度调整
                red = clamp((int)((red - 128) * contrast + 128 + brightness));
                green = clamp((int)((green - 128) * contrast + 128 + brightness));
                blue = clamp((int)((blue - 128) * contrast + 128 + brightness));

                int newRgb = (alpha << 24) | (red << 16) | (green << 8) | blue;
                enhanced.setRGB(x, y, newRgb);
            }
        }

        return enhanced;
    }

    /**
     * 裁剪感兴趣区域
     * @param image 原始图像
     * @param x 起始x坐标
     * @param y 起始y坐标
     * @param width 裁剪宽度
     * @param height 裁剪高度
     * @return 裁剪后的图像
     */
    public BufferedImage cropRegionOfInterest(BufferedImage image, int x, int y, int width, int height) {
        // 边界检查
        x = Math.max(0, x);
        y = Math.max(0, y);
        width = Math.min(image.getWidth() - x, width);
        height = Math.min(image.getHeight() - y, height);

        return image.getSubimage(x, y, width, height);
    }

    /**
     * 缩放图像以增强小目标
     * @param image 原始图像
     * @param scale 缩放因子
     * @return 缩放后的图像
     */
    public static BufferedImage scaleImage(BufferedImage image, double scale) {
        int newWidth = (int) (image.getWidth() * scale);
        int newHeight = (int) (image.getHeight() * scale);

        BufferedImage scaledImage = new BufferedImage(newWidth, newHeight, image.getType());
        Graphics2D g2d = scaledImage.createGraphics();

        // 使用高质量渲染
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g2d.drawImage(image, 0, 0, newWidth, newHeight, null);
        g2d.dispose();

        return scaledImage;
    }

    /**
     * 限制像素值在0-255范围内
     * @param value 像素值
     * @return 限制后的值
     */
    private static int clamp(int value) {
        return Math.min(255, Math.max(0, value));
    }

    public static void main(String[] args) throws IOException {
        //读取图片文件
        String string = fileToBase64("C:/Users/Administrator.DESKTOP-TNCVPGT/Desktop/work_file/图片/3.png");
        //byte[] bytes = preprocessFrameForSmallObjects(decode);
       // String string = Base64.getEncoder().encodeToString(decode);
        System.out.println( string);
    }

    public static String fileToBase64(String filePath) throws IOException {
        File file = new File(filePath);

        // 检查文件是否存在
        if (!file.exists()) {
            throw new IOException("文件不存在: " + filePath);
        }

        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] fileContent = new byte[(int) file.length()];
            fis.read(fileContent);
            byte[] bytes = preprocessFrameForSmallObjects(fileContent);
            return Base64.getEncoder().encodeToString(bytes);
        }
    }
}
