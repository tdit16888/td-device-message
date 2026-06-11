package org.td.message.ffmpeg.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.config.ImageProcessConfig;
import org.td.message.ffmpeg.dto.ImageSize;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.awt.image.RescaleOp;
import java.io.*;
import java.util.Base64;

import static org.td.message.ffmpeg.util.FrameImageProcessorUtil.preprocessFrameForSmallObjects;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 图片剪裁
 * @since : 2025-09-26
 */
@Slf4j
@Component
public class ImageProcessingUtil {

    public static void main(String[] args) {

    }
//    // Base64前缀检测
//    private static final String BASE64_PREFIX = "data:image";
//
//    // 默认配置参数
//    private static final double DEFAULT_CROP_RATIO = 0.8;
//    private static final float DEFAULT_CONTRAST_FACTOR = 1.2f;
//    private static final float DEFAULT_BLEND_ALPHA = 0.7f;
//
//    @Value("${frame.processor.enable-crop:true}")
//    private boolean enableCrop;
//
//    @Value("${frame.processor.enable-enhancement:true}")
//    private boolean enableEnhancement;
//
//    @Value("${frame.processor.crop-ratio:0.8}")
//    private double cropRatio;
//
//    @Value("${frame.processor.enhance-small-targets:true}")
//    private boolean enhanceSmallTargets;
//
//    /**
//     * 处理图像数据（自动检测Base64或原始字节，保持原始尺寸）
//     */
//    public byte[] processImage(byte[] imageData) throws Exception {
//        return processImage(imageData, new ImageProcessConfig());
//    }
//
//    public static void main(String[] args) throws IOException {
//        //读取图片文件
//        String string = fileToBase64("C:/Users/Administrator.DESKTOP-TNCVPGT/Desktop/work_file/图片/3.png");
//        //byte[] bytes = preprocessFrameForSmallObjects(decode);
//        // String string = Base64.getEncoder().encodeToString(decode);
//        System.out.println(string);
//    }
//
//    public static String fileToBase64(String filePath) throws IOException {
//        File file = new File(filePath);
//
//        // 检查文件是否存在
//        if (!file.exists()) {
//            throw new IOException("文件不存在: " + filePath);
//        }
//
//        try (FileInputStream fis = new FileInputStream(file)) {
//            byte[] fileContent = new byte[(int) file.length()];
//            fis.read(fileContent);
//            ImageProcessingUtil processingUtil = new ImageProcessingUtil();
//            byte[] bytes = processingUtil.processImage(fileContent);
//            return Base64.getEncoder().encodeToString(bytes);
//        } catch (Exception e) {
//            throw new RuntimeException(e);
//        }
//    }
//
//    /**
//     * 处理图像数据（使用自定义配置，保持原始尺寸）
//     */
//    public byte[] processImage(byte[] imageData, ImageProcessConfig config) throws Exception {
//        if (imageData == null || imageData.length == 0) {
//            throw new IllegalArgumentException("图像数据不能为空");
//        }
//
//        // 检测是否为Base64编码的图片数据
//        boolean isBase64 = isBase64Image(imageData);
//        byte[] imageBytes;
//
//        if (isBase64) {
//            imageBytes = decodeBase64Image(imageData);
//            log.debug("检测到Base64图像数据，解码后大小: {} bytes", imageBytes.length);
//        } else {
//            imageBytes = imageData;
//            log.debug("处理原始图像数据，大小: {} bytes", imageBytes.length);
//        }
//
//        // 处理图像（保持原始尺寸）
//        return processImageData(imageBytes, config);
//    }
//
//    /**
//     * 检查是否为Base64图像数据
//     */
//    public boolean isBase64Image(byte[] imageData) {
//        if (imageData == null || imageData.length == 0) {
//            return false;
//        }
//
//        try {
//            String dataStr = new String(imageData);
//            return dataStr.startsWith(BASE64_PREFIX);
//        } catch (Exception e) {
//            return false;
//        }
//    }
//
//    /**
//     * Base64解码
//     */
//    public byte[] decodeBase64Image(byte[] base64Data) {
//        try {
//            String base64Str = new String(base64Data);
//            String pureBase64 = extractPureBase64(base64Str);
//            return Base64.getDecoder().decode(pureBase64);
//        } catch (Exception e) {
//            throw new IllegalArgumentException("Base64解码失败", e);
//        }
//    }
//
//    /**
//     * 核心图像处理方法（保持原始尺寸）
//     */
//    private byte[] processImageData(byte[] imageBytes, ImageProcessConfig config) throws Exception {
//        ByteArrayInputStream bais = new ByteArrayInputStream(imageBytes);
//        BufferedImage originalImage = ImageIO.read(bais);
//
//        if (originalImage == null) {
//            throw new IllegalArgumentException("无法解码图像数据");
//        }
//
//        int originalWidth = originalImage.getWidth();
//        int originalHeight = originalImage.getHeight();
//
//        log.debug("原始图像尺寸: {}x{}", originalWidth, originalHeight);
//
//        // 使用原始尺寸更新配置
//        config.setOriginalWidth(originalWidth);
//        config.setOriginalHeight(originalHeight);
//
//        BufferedImage processedImage = originalImage;
//
//        // 1. 图像剪裁（使用原始尺寸进行计算）
//        if (config.isEnableCrop() && shouldCrop(originalImage, config)) {
//            processedImage = cropImageCenter(processedImage, config.getCropRatio());
//            log.debug("图像剪裁完成: {}x{} -> {}x{}",
//                originalWidth, originalHeight,
//                processedImage.getWidth(), processedImage.getHeight());
//        }
//
//        // 2. 图像尺寸调整 - 不再强制调整尺寸，保持原始或剪裁后的尺寸
//        if (config.isResizeEnabled() && shouldResize(processedImage, config)) {
//            // 只有当配置了目标尺寸且与当前尺寸不同时才调整
//            if (config.hasTargetSize() && !isSameSize(processedImage, config)) {
//                processedImage = resizeImage(processedImage, config.getTargetWidth(), config.getTargetHeight());
//                log.debug("图像尺寸调整完成: {}x{}", processedImage.getWidth(), processedImage.getHeight());
//            }
//        }
//
//        // 3. 图像增强
//        if (config.isEnableEnhancement()) {
//            processedImage = enhanceImage(processedImage, config);
//            log.debug("图像增强完成");
//        }
//
//        // 4. 小目标识别增强
//        if (config.isEnhanceSmallTargets()) {
//            processedImage = enhanceSmallTargets(processedImage, config);
//            log.debug("小目标增强完成");
//        }
//
//        log.debug("最终图像尺寸: {}x{}", processedImage.getWidth(), processedImage.getHeight());
//
//        // 转换为指定格式返回
//        return bufferedImageToBytes(processedImage, config.getOutputFormat());
//    }
//
//    /**
//     * 中心剪裁图像（基于原始尺寸）
//     */
//    public BufferedImage cropImageCenter(BufferedImage image, double ratio) {
//        if (ratio >= 1.0 || ratio <= 0) {
//            return image;
//        }
//
//        int width = image.getWidth();
//        int height = image.getHeight();
//
//        int newWidth = (int) (width * ratio);
//        int newHeight = (int) (height * ratio);
//
//        // 确保新尺寸不超过原尺寸
//        newWidth = Math.min(newWidth, width);
//        newHeight = Math.min(newHeight, height);
//
//        // 计算剪裁区域（中心区域）
//        int x = (width - newWidth) / 2;
//        int y = (height - newHeight) / 2;
//
//        BufferedImage croppedImage = new BufferedImage(newWidth, newHeight, image.getType());
//        Graphics2D g = croppedImage.createGraphics();
//        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
//        g.drawImage(image, 0, 0, newWidth, newHeight, x, y, x + newWidth, y + newHeight, null);
//        g.dispose();
//
//        return croppedImage;
//    }
//
//    /**
//     * 调整图像尺寸（可选，仅在明确指定目标尺寸时使用）
//     */
//    public BufferedImage resizeImage(BufferedImage image, int targetWidth, int targetHeight) {
//        if (image.getWidth() == targetWidth && image.getHeight() == targetHeight) {
//            return image;
//        }
//
//        BufferedImage resizedImage = new BufferedImage(targetWidth, targetHeight, image.getType());
//        Graphics2D g = resizedImage.createGraphics();
//
//        // 设置渲染质量
//        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
//        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
//        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
//
//        g.drawImage(image, 0, 0, targetWidth, targetHeight, null);
//        g.dispose();
//
//        return resizedImage;
//    }
//
//    /**
//     * 图像增强（对比度、锐化等）- 保持原始尺寸
//     */
//    public BufferedImage enhanceImage(BufferedImage image, ImageProcessConfig config) {
//        BufferedImage enhancedImage = image;
//
//        // 1. 对比度增强
//        if (config.isContrastEnhancement()) {
//            enhancedImage = enhanceContrast(enhancedImage, config.getContrastFactor());
//        }
//
//        // 2. 锐化处理
//        if (config.isSharpening()) {
//            enhancedImage = sharpenImage(enhancedImage);
//        }
//
//        // 3. 直方图均衡化
//        if (config.isHistogramEqualization()) {
//            enhancedImage = equalizeHistogram(enhancedImage);
//        }
//
//        return enhancedImage;
//    }
//
//    /**
//     * 对比度增强
//     */
//    public BufferedImage enhanceContrast(BufferedImage image, float contrastFactor) {
//        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());
//        float brightnessFactor = 1.0f; // 亮度调整
//
//        RescaleOp rescaleOp = new RescaleOp(contrastFactor, brightnessFactor * 255 * (1 - contrastFactor), null);
//        return rescaleOp.filter(image, result);
//    }
//
//    /**
//     * 图像锐化
//     */
//    public BufferedImage sharpenImage(BufferedImage image) {
//        float[] sharpenMatrix = {
//            0.0f, -0.2f, 0.0f,
//            -0.2f, 1.8f, -0.2f,
//            0.0f, -0.2f, 0.0f
//        };
//
//        Kernel kernel = new Kernel(3, 3, sharpenMatrix);
//        ConvolveOp convolveOp = new ConvolveOp(kernel, ConvolveOp.EDGE_NO_OP, null);
//        return convolveOp.filter(image, null);
//    }
//
//    /**
//     * 直方图均衡化
//     */
//    public BufferedImage equalizeHistogram(BufferedImage image) {
//        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());
//
//        // 简化版的直方图均衡化
//        int[] lut = new int[256];
//        for (int i = 0; i < 256; i++) {
//            lut[i] = (int) (255 * Math.sqrt(i / 255.0));
//        }
//
//        for (int y = 0; y < image.getHeight(); y++) {
//            for (int x = 0; x < image.getWidth(); x++) {
//                int rgb = image.getRGB(x, y);
//                Color color = new Color(rgb);
//
//                int red = lut[color.getRed()];
//                int green = lut[color.getGreen()];
//                int blue = lut[color.getBlue()];
//
//                Color newColor = new Color(red, green, blue);
//                result.setRGB(x, y, newColor.getRGB());
//            }
//        }
//
//        return result;
//    }
//
//    /**
//     * 小目标识别增强
//     */
//    public BufferedImage enhanceSmallTargets(BufferedImage image, ImageProcessConfig config) {
//        // 使用边缘检测增强小目标
//        BufferedImage edgeImage = detectEdges(image);
//
//        // 将边缘图像与原图叠加，增强边缘特征
//        return blendImages(image, edgeImage, config.getBlendAlpha());
//    }
//
//    /**
//     * 边缘检测（Sobel算子）
//     */
//    public BufferedImage detectEdges(BufferedImage image) {
//        BufferedImage grayImage = toGrayScale(image);
//        BufferedImage edgeImage = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
//
//        int[][] sobelX = {{-1, 0, 1}, {-2, 0, 2}, {-1, 0, 1}};
//        int[][] sobelY = {{-1, -2, -1}, {0, 0, 0}, {1, 2, 1}};
//
//        for (int y = 1; y < grayImage.getHeight() - 1; y++) {
//            for (int x = 1; x < grayImage.getWidth() - 1; x++) {
//                int gx = 0, gy = 0;
//
//                // 应用Sobel算子
//                for (int ky = -1; ky <= 1; ky++) {
//                    for (int kx = -1; kx <= 1; kx++) {
//                        int pixel = new Color(grayImage.getRGB(x + kx, y + ky)).getRed();
//                        gx += sobelX[ky + 1][kx + 1] * pixel;
//                        gy += sobelY[ky + 1][kx + 1] * pixel;
//                    }
//                }
//
//                int magnitude = (int) Math.sqrt(gx * gx + gy * gy);
//                magnitude = Math.min(255, Math.max(0, magnitude));
//
//                Color edgeColor = new Color(magnitude, magnitude, magnitude);
//                edgeImage.setRGB(x, y, edgeColor.getRGB());
//            }
//        }
//
//        return edgeImage;
//    }
//
//    /**
//     * 转换为灰度图像
//     */
//    public BufferedImage toGrayScale(BufferedImage image) {
//        BufferedImage grayImage = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
//        Graphics g = grayImage.getGraphics();
//        g.drawImage(image, 0, 0, null);
//        g.dispose();
//        return grayImage;
//    }
//
//    /**
//     * 图像混合
//     */
//    public BufferedImage blendImages(BufferedImage image1, BufferedImage image2, float alpha) {
//        BufferedImage blended = new BufferedImage(image1.getWidth(), image1.getHeight(), image1.getType());
//
//        for (int y = 0; y < image1.getHeight(); y++) {
//            for (int x = 0; x < image1.getWidth(); x++) {
//                Color color1 = new Color(image1.getRGB(x, y));
//                Color color2 = new Color(image2.getRGB(x, y));
//
//                int red = (int) (color1.getRed() * alpha + color2.getRed() * (1 - alpha));
//                int green = (int) (color1.getGreen() * alpha + color2.getGreen() * (1 - alpha));
//                int blue = (int) (color1.getBlue() * alpha + color2.getBlue() * (1 - alpha));
//
//                red = Math.min(255, Math.max(0, red));
//                green = Math.min(255, Math.max(0, green));
//                blue = Math.min(255, Math.max(0, blue));
//
//                blended.setRGB(x, y, new Color(red, green, blue).getRGB());
//            }
//        }
//
//        return blended;
//    }
//
//    /**
//     * 提取纯Base64数据
//     */
//    private String extractPureBase64(String base64Data) {
//        if (base64Data.contains("base64,")) {
//            return base64Data.split("base64,")[1];
//        }
//        return base64Data;
//    }
//
//    /**
//     * BufferedImage转换为字节数组
//     */
//    public byte[] bufferedImageToBytes(BufferedImage image, String format) throws Exception {
//        ByteArrayOutputStream baos = new ByteArrayOutputStream();
//        ImageIO.write(image, format, baos);
//        return baos.toByteArray();
//    }
//
//    /**
//     * 判断是否需要剪裁
//     */
//    private boolean shouldCrop(BufferedImage image, ImageProcessConfig config) {
//        // 只有当剪裁比例有效且图像足够大时才剪裁
//        return config.getCropRatio() < 1.0 && config.getCropRatio() > 0 &&
//            (image.getWidth() > 100 || image.getHeight() > 100); // 避免对小图像剪裁
//    }
//
//    /**
//     * 判断是否需要调整尺寸
//     */
//    private boolean shouldResize(BufferedImage image, ImageProcessConfig config) {
//        return config.hasTargetSize() && !isSameSize(image, config);
//    }
//
//    /**
//     * 判断图像尺寸是否与目标尺寸相同
//     */
//    private boolean isSameSize(BufferedImage image, ImageProcessConfig config) {
//        return image.getWidth() == config.getTargetWidth() &&
//            image.getHeight() == config.getTargetHeight();
//    }
//
//    /**
//     * 获取默认配置（保持原始尺寸）
//     */
//    public ImageProcessConfig getDefaultConfig() {
//        return ImageProcessConfig.builder()
//            .enableCrop(enableCrop)
//            .enableEnhancement(enableEnhancement)
//            .cropRatio(cropRatio)
//            .resizeEnabled(false) // 默认不调整尺寸，保持原始尺寸
//            .enhanceSmallTargets(enhanceSmallTargets)
//            .build();
//    }
//
//    /**
//     * 获取图像尺寸信息
//     */
//    public ImageSize getImageSize(byte[] imageData) throws Exception {
//        boolean isBase64 = isBase64Image(imageData);
//        byte[] imageBytes = isBase64 ? decodeBase64Image(imageData) : imageData;
//
//        ByteArrayInputStream bais = new ByteArrayInputStream(imageBytes);
//        BufferedImage image = ImageIO.read(bais);
//
//        if (image == null) {
//            throw new IllegalArgumentException("无法解码图像数据");
//        }
//
//        return ImageSize.builder()
//            .width(image.getWidth())
//            .height(image.getHeight())
//            .isBase64(isBase64)
//            .build();
//    }
}
