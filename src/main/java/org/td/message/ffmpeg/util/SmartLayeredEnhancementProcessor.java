package org.td.message.ffmpeg.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.config.SmartEnhanceConfig;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.*;
import java.util.Base64;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 图片裁剪
 * @since : 2025-09-27
 */
@Slf4j
@Component
public class SmartLayeredEnhancementProcessor {
    private static final String BASE64_PREFIX = "data:image";

    /**
     * 智能分层增强
     */
    public byte[] enhanceSmartly(byte[] imageData) throws Exception {
        SmartEnhanceConfig config = SmartEnhanceConfig.builder()
            .baseSharpness(0.6f)    // 基础清晰度增强
            .targetThreshold(30)    // 小目标检测阈值
            .outputQuality(0.98f)   // 输出质量
            .build();
        return enhanceSmartly(imageData, config);
    }
    public static void main(String[] args) throws IOException {
        //读取图片文件
        String string = fileToBase64("C:/Users/Administrator.DESKTOP-TNCVPGT/Desktop/work_file/图片/3.png");
        //byte[] bytes = preprocessFrameForSmallObjects(decode);
        // String string = Base64.getEncoder().encodeToString(decode);
        System.out.println(string);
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
            SmartLayeredEnhancementProcessor processor = new SmartLayeredEnhancementProcessor();
            byte[] bytes = processor.enhanceSmartly(fileContent);
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
    public byte[] enhanceSmartly(byte[] imageData, SmartEnhanceConfig config) throws Exception {
        if (imageData == null || imageData.length == 0) {
            throw new IllegalArgumentException("图像数据不能为空");
        }

        boolean isBase64 = isBase64Image(imageData);
        byte[] imageBytes = isBase64 ? decodeBase64Image(imageData) : imageData;

        return processLayeredEnhancement(imageBytes, config);
    }

    /**
     * 分层增强处理流程
     */
    private byte[] processLayeredEnhancement(byte[] imageBytes, SmartEnhanceConfig config) throws Exception {
        ByteArrayInputStream bais = new ByteArrayInputStream(imageBytes);
        BufferedImage originalImage = ImageIO.read(bais);

        if (originalImage == null) {
            throw new IllegalArgumentException("无法解码图像数据");
        }

        //log.info("开始智能分层增强，原始尺寸: {}x{}",
         //   originalImage.getWidth(), originalImage.getHeight());

        // 1. 基础清晰度增强（整体图像）
        BufferedImage baseEnhanced = enhanceBaseClarity(originalImage, config);
        //log.info("基础清晰度增强完成");

        // 2. 小目标检测和专门增强
        BufferedImage targetEnhanced = enhanceSmallTargets(baseEnhanced, config);
        //log.info("小目标专门增强完成");

        // 3. 智能融合：保持整体质量的同时增强细节
        BufferedImage finalImage = smartBlendLayers(originalImage, baseEnhanced, targetEnhanced, config);
        //log.info("智能融合完成");

        // 4. 最终质量优化
        BufferedImage optimizedImage = finalQualityOptimization(finalImage, config);
        //log.info("最终质量优化完成");

        return encodeWithBestQuality(optimizedImage, config);
    }

    /**
     * 基础清晰度增强（整体图像）
     */
    private BufferedImage enhanceBaseClarity(BufferedImage image, SmartEnhanceConfig config) {
        BufferedImage enhanced = image;

        // 1. 智能自适应锐化（根据图像内容调整）
        enhanced = adaptiveSmartSharpen(enhanced, config);

        // 2. 高频细节增强（保护性增强）
        enhanced = enhanceHighFrequencyDetails(enhanced, config);

        // 3. 对比度优化（提升视觉清晰度）
        enhanced = optimizeContrastForClarity(enhanced, config);

        return enhanced;
    }

    /**
     * 智能自适应锐化
     */
    private BufferedImage adaptiveSmartSharpen(BufferedImage image, SmartEnhanceConfig config) {
        // 分析图像内容决定锐化策略
        ImageAnalysisResult analysis = analyzeImageContent(image);

        float sharpenStrength = config.getBaseSharpness();

        // 根据图像特性调整锐化强度
        if (analysis.hasStrongEdges) {
            sharpenStrength *= 0.8f; // 边缘多的图像减少锐化
        }
        if (analysis.isNoisy) {
            sharpenStrength *= 0.6f; // 噪声多的图像大幅减少锐化
        }
        if (analysis.isBlurry) {
            sharpenStrength *= 1.2f; // 模糊图像适当增加锐化
        }

        // 应用保守的USM锐化
        return conservativeUnsharpMask(image, sharpenStrength, config.getSharpnessRadius());
    }

    /**
     * 保守USM锐化
     */
    private BufferedImage conservativeUnsharpMask(BufferedImage image, float amount, float radius) {
        // 轻度高斯模糊
        BufferedImage blurred = gaussianBlur(image, radius);

        BufferedImage sharpened = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());

        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                Color original = new Color(image.getRGB(x, y));
                Color blur = new Color(blurred.getRGB(x, y));

                // 计算边缘强度
                int edgeStrength = calculateEdgeStrength(original, blur);

                // 自适应锐化量：边缘区域强锐化，平坦区域弱锐化
                float adaptiveAmount = amount * (0.3f + 0.7f * edgeStrength / 255.0f);

                int r = (int) (original.getRed() + (original.getRed() - blur.getRed()) * adaptiveAmount);
                int g = (int) (original.getGreen() + (original.getGreen() - blur.getGreen()) * adaptiveAmount);
                int b = (int) (original.getBlue() + (original.getBlue() - blur.getBlue()) * adaptiveAmount);

                sharpened.setRGB(x, y, new Color(clamp(r), clamp(g), clamp(b)).getRGB());
            }
        }

        return sharpened;
    }

    /**
     * 高频细节增强
     */
    private BufferedImage enhanceHighFrequencyDetails(BufferedImage image, SmartEnhanceConfig config) {
        // 使用拉普拉斯滤波器增强高频细节
        float[] laplacianKernel = {
            -0.1f, -0.1f, -0.1f,
            -0.1f,  1.8f, -0.1f,
            -0.1f, -0.1f, -0.1f
        };

        Kernel kernel = new Kernel(3, 3, laplacianKernel);
        ConvolveOp convolveOp = new ConvolveOp(kernel, ConvolveOp.EDGE_NO_OP, null);
        BufferedImage detailEnhanced = convolveOp.filter(image, null);

        // 与原图混合，保护整体质量
        return blendImages(image, detailEnhanced, 0.3f);
    }

    /**
     * 小目标专门增强
     */
    private BufferedImage enhanceSmallTargets(BufferedImage image, SmartEnhanceConfig config) {
        // 1. 检测小目标区域
        TargetDetectionResult detection = detectSmallTargets(image, config);

        // 2. 对小目标区域进行超分辨率增强
        BufferedImage targetEnhanced = applyTargetSuperResolution(image, detection, config);

        return targetEnhanced;
    }

    /**
     * 检测小目标区域
     */
    private TargetDetectionResult detectSmallTargets(BufferedImage image, SmartEnhanceConfig config) {
        TargetDetectionResult result = new TargetDetectionResult();
        BufferedImage mask = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);

        BufferedImage grayImage = toGrayScale(image);
        int width = image.getWidth();
        int height = image.getHeight();

        // 多尺度小目标检测
//        for (int scale = 1; scale <= 3; scale++) {
//            int blockSize = 4 * scale;
//
//            for (int y = blockSize; y < height - blockSize; y += blockSize) {
//                for (int x = blockSize; x < width - blockSize; x += blockSize) {
//
//                    // 分析局部区域特征
//                    RegionAnalysis region = analyzeRegion(grayImage, x, y, blockSize);
//
//                    // 判断是否为小目标
//                    if (isSmallTarget(region, config)) {
//                        markTargetRegion(mask, x, y, blockSize, 255);
//                        result.targetCount++;
//                    }
//                }
//            }
//        }

        result.mask = mask;
        return result;
    }

    /**
     * 小目标超分辨率增强
     */
    private BufferedImage applyTargetSuperResolution(BufferedImage image, TargetDetectionResult detection,
                                                     SmartEnhanceConfig config) {
        BufferedImage enhanced = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());

        // 复制原图
        Graphics2D g = enhanced.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();

        // 对小目标区域进行专门增强
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int maskValue = new Color(detection.mask.getRGB(x, y)).getRed();

                if (maskValue > config.getTargetThreshold()) {
                    // 小目标区域：应用局部超分辨率和细节增强
                    Color enhancedPixel = enhanceTargetPixel(image, x, y, maskValue, config);
                    enhanced.setRGB(x, y, enhancedPixel.getRGB());
                }
            }
        }

        return enhanced;
    }

    /**
     * 小目标像素增强
     */
    private Color enhanceTargetPixel(BufferedImage image, int x, int y, int maskValue, SmartEnhanceConfig config) {
        Color original = new Color(image.getRGB(x, y));

        // 提取局部区域
        BufferedImage localPatch = extractLocalPatch(image, x, y, 5);

        // 局部对比度增强
        Color contrastEnhanced = enhanceLocalContrast(original, localPatch, config);

        // 边缘锐化
        Color edgeEnhanced = enhanceEdges(contrastEnhanced, localPatch, config);

        // 细节增强
        Color detailEnhanced = enhanceDetails(edgeEnhanced, localPatch, config);

        return detailEnhanced;
    }

    /**
     * 智能分层融合
     */
    private BufferedImage smartBlendLayers(BufferedImage original, BufferedImage baseEnhanced,
                                           BufferedImage targetEnhanced, SmartEnhanceConfig config) {
        BufferedImage result = new BufferedImage(original.getWidth(), original.getHeight(), original.getType());

        for (int y = 0; y < original.getHeight(); y++) {
            for (int x = 0; x < original.getWidth(); x++) {
                Color origColor = new Color(original.getRGB(x, y));
                Color baseColor = new Color(baseEnhanced.getRGB(x, y));
                Color targetColor = new Color(targetEnhanced.getRGB(x, y));

                // 计算融合权重
                float baseWeight = calculateBaseWeight(origColor, baseColor, config);
                float targetWeight = calculateTargetWeight(origColor, targetColor, config);

                // 归一化权重
                float totalWeight = baseWeight + targetWeight;
                baseWeight /= totalWeight;
                targetWeight /= totalWeight;

                // 加权融合
                int r = (int) (baseColor.getRed() * baseWeight + targetColor.getRed() * targetWeight);
                int g = (int) (baseColor.getGreen() * baseWeight + targetColor.getGreen() * targetWeight);
                int b = (int) (baseColor.getBlue() * baseWeight + targetColor.getBlue() * targetWeight);

                result.setRGB(x, y, new Color(clamp(r), clamp(g), clamp(b)).getRGB());
            }
        }

        return result;
    }

    /**
     * 最终质量优化
     */
    private BufferedImage finalQualityOptimization(BufferedImage image, SmartEnhanceConfig config) {
        BufferedImage optimized = image;

        // 1. 色彩平衡优化
        optimized = optimizeColorBalance(optimized, config);

        // 2. 轻度降噪（保护细节）
        optimized = lightNoiseReduction(optimized, config);

        // 3. 伽马校正优化
        optimized = optimizeGamma(optimized, config);

        return optimized;
    }

    // 辅助方法
    private int clamp(int value) {
        return Math.min(255, Math.max(0, value));
    }

    private BufferedImage blendImages(BufferedImage img1, BufferedImage img2, float alpha) {
        BufferedImage blended = new BufferedImage(img1.getWidth(), img1.getHeight(), img1.getType());
        for (int y = 0; y < img1.getHeight(); y++) {
            for (int x = 0; x < img1.getWidth(); x++) {
                Color c1 = new Color(img1.getRGB(x, y));
                Color c2 = new Color(img2.getRGB(x, y));
                int r = (int) (c1.getRed() * (1-alpha) + c2.getRed() * alpha);
                int g = (int) (c1.getGreen() * (1-alpha) + c2.getGreen() * alpha);
                int b = (int) (c1.getBlue() * (1-alpha) + c2.getBlue() * alpha);
                blended.setRGB(x, y, new Color(clamp(r), clamp(g), clamp(b)).getRGB());
            }
        }
        return blended;
    }

    private BufferedImage gaussianBlur(BufferedImage image, float radius) {
        int size = (int) (radius * 2 + 1);
        float[] kernel = new float[size*size];
        float sum = 0;
        int center = size/2;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dist = (x-center)*(x-center) + (y-center)*(y-center);
                kernel[y*size+x] = (float) Math.exp(-dist/(2*radius*radius));
                sum += kernel[y*size+x];
            }
        }
        for (int i = 0; i < kernel.length; i++) kernel[i] /= sum;
        Kernel gaussian = new Kernel(size, size, kernel);
        ConvolveOp op = new ConvolveOp(gaussian, ConvolveOp.EDGE_NO_OP, null);
        return op.filter(image, null);
    }

    private int calculateEdgeStrength(Color original, Color blur) {
        return Math.abs(original.getRed() - blur.getRed()) +
            Math.abs(original.getGreen() - blur.getGreen()) +
            Math.abs(original.getBlue() - blur.getBlue());
    }

    private BufferedImage toGrayScale(BufferedImage image) {
        BufferedImage gray = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics g = gray.getGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return gray;
    }

    // 需要实现的其他方法（简化版）
    private ImageAnalysisResult analyzeImageContent(BufferedImage image) {
        ImageAnalysisResult result = new ImageAnalysisResult();
        // 简化实现：实际需要复杂的图像分析
        result.hasStrongEdges = true;
        result.isNoisy = false;
        result.isBlurry = false;
        return result;
    }

    private RegionAnalysis analyzeRegion(BufferedImage grayImage, int x, int y, int size) {
        RegionAnalysis analysis = new RegionAnalysis();

        int width = grayImage.getWidth();
        int height = grayImage.getHeight();
        int startX = Math.max(0, x - size/2);
        int startY = Math.max(0, y - size/2);
        int endX = Math.min(width, x + size/2);
        int endY = Math.min(height, y + size/2);

        // 计算区域统计特征
        int sum = 0;
        int sumSquares = 0;
        int min = 255;
        int max = 0;
        int pixelCount = 0;

        for (int py = startY; py < endY; py++) {
            for (int px = startX; px < endX; px++) {
                int grayValue = new Color(grayImage.getRGB(px, py)).getRed();
                sum += grayValue;
                sumSquares += grayValue * grayValue;
                min = Math.min(min, grayValue);
                max = Math.max(max, grayValue);
                pixelCount++;
            }
        }

        if (pixelCount > 0) {
            // 计算均值和标准差
            double mean = (double) sum / pixelCount;
            double variance = (double) sumSquares / pixelCount - mean * mean;
            double stdDev = Math.sqrt(Math.max(0, variance));

            // 设置分析结果
            analysis.mean = mean;
            analysis.stdDev = stdDev;
            analysis.contrast = (max - min) / 255.0f;
            analysis.size = pixelCount;
        }

        return analysis;
    }

    private boolean isSmallTarget(RegionAnalysis region, SmartEnhanceConfig config) {
        // 根据区域特征判断是否为小目标
        // 小目标通常具有以下特征:
        // 1. 区域尺寸较小
        // 2. 对比度较高
        // 3. 纹理相对均匀(标准差较小)

        if (region.size <= 0) {
            return false;
        }

        // 小目标尺寸判断(假设小目标区域像素数在16-144之间)
        boolean isProperSize = region.size >= 16 && region.size <= 144;

        // 高对比度判断
        boolean hasHighContrast = region.contrast > 0.3f;

        // 中等纹理复杂度(避免过于平坦或过于复杂的区域)
        boolean hasModerateTexture = region.stdDev > 10 && region.stdDev < 100;

        return isProperSize && hasHighContrast && hasModerateTexture;
    }

    private void markTargetRegion(BufferedImage mask, int x, int y, int size, int value) {
//        int width = mask.getWidth();
//        int height = mask.getHeight();
//        int halfSize = size / 2;
//
//        // 在掩码上标记目标区域(使用圆形标记)
//        for (int dy = -halfSize; dy <= halfSize; dy++) {
//            for (int dx = -halfSize; dx <= halfSize; dx++) {
//                int px = x + dx;
//                int py = y + dy;
//
//                // 检查边界
//                if (px >= 0 && px < width && py >= 0 && py < height) {
//                    // 圆形区域判断
//                    if (dx * dx + dy * dy <= halfSize * halfSize) {
//                        Color markColor = new Color(value, value, value);
//                        mask.setRGB(px, py, markColor.getRGB());
//                    }
//                }
//            }
//        }
    }

//    private RegionAnalysis analyzeRegion(BufferedImage grayImage, int x, int y, int size) {
//        RegionAnalysis analysis = new RegionAnalysis();
//        // 简化实现
//        return analysis;
//    }
//
//    private boolean isSmallTarget(RegionAnalysis region, SmartEnhanceConfig config) {
//        // 简化实现
//        return true;
//    }
//
//    private void markTargetRegion(BufferedImage mask, int x, int y, int size, int value) {
//        // 简化实现
//    }

    private BufferedImage extractLocalPatch(BufferedImage image, int x, int y, int size) {
        int startX = Math.max(0, x - size/2);
        int startY = Math.max(0, y - size/2);
        int endX = Math.min(image.getWidth(), x + size/2);
        int endY = Math.min(image.getHeight(), y + size/2);
        return image.getSubimage(startX, startY, endX-startX, endY-startY);
    }

    private Color enhanceLocalContrast(Color pixel, BufferedImage patch, SmartEnhanceConfig config) {
        // 计算局部区域的直方图
        int[] histogram = new int[256];
        int totalPixels = 0;

        for (int y = 0; y < patch.getHeight(); y++) {
            for (int x = 0; x < patch.getWidth(); x++) {
                Color patchPixel = new Color(patch.getRGB(x, y));
                int gray = (patchPixel.getRed() + patchPixel.getGreen() + patchPixel.getBlue()) / 3;
                histogram[gray]++;
                totalPixels++;
            }
        }

        // 计算累积分布函数
        int[] cdf = new int[256];
        cdf[0] = histogram[0];
        for (int i = 1; i < 256; i++) {
            cdf[i] = cdf[i-1] + histogram[i];
        }

        // 获取当前像素的灰度值
        int grayValue = (pixel.getRed() + pixel.getGreen() + pixel.getBlue()) / 3;

        // 应用直方图均衡化
        int equalizedGray = (int) ((double) cdf[grayValue] / totalPixels * 255);

        // 保持原始色彩比例
        float ratio = (float) equalizedGray / Math.max(grayValue, 1);
        int r = clamp((int) (pixel.getRed() * ratio));
        int g = clamp((int) (pixel.getGreen() * ratio));
        int b = clamp((int) (pixel.getBlue() * ratio));

        return new Color(r, g, b);
    }

    private Color enhanceEdges(Color pixel, BufferedImage patch, SmartEnhanceConfig config) {
        // 使用Sobel算子检测边缘并增强
        int width = patch.getWidth();
        int height = patch.getHeight();
        int centerX = width / 2;
        int centerY = height / 2;

        if (centerX > 0 && centerX < width - 1 && centerY > 0 && centerY < height - 1) {
            // 计算梯度
            int gx = 0, gy = 0;

            // Sobel X方向
            gx += -1 * getGrayValue(patch, centerX-1, centerY-1);
            gx += -2 * getGrayValue(patch, centerX-1, centerY);
            gx += -1 * getGrayValue(patch, centerX-1, centerY+1);
            gx +=  1 * getGrayValue(patch, centerX+1, centerY-1);
            gx +=  2 * getGrayValue(patch, centerX+1, centerY);
            gx +=  1 * getGrayValue(patch, centerX+1, centerY+1);

            // Sobel Y方向
            gy += -1 * getGrayValue(patch, centerX-1, centerY-1);
            gy += -2 * getGrayValue(patch, centerX, centerY-1);
            gy += -1 * getGrayValue(patch, centerX+1, centerY-1);
            gy +=  1 * getGrayValue(patch, centerX-1, centerY+1);
            gy +=  2 * getGrayValue(patch, centerX, centerY+1);
            gy +=  1 * getGrayValue(patch, centerX+1, centerY+1);

            // 计算梯度幅度
            int gradientMagnitude = (int) Math.sqrt(gx * gx + gy * gy);

            // 根据边缘强度增强像素
            float edgeEnhancement = 1.0f + (gradientMagnitude / 255.0f) * 0.3f;

            int r = clamp((int) (pixel.getRed() * edgeEnhancement));
            int g = clamp((int) (pixel.getGreen() * edgeEnhancement));
            int b = clamp((int) (pixel.getBlue() * edgeEnhancement));

            return new Color(r, g, b);
        }

        return pixel;
    }

    private Color enhanceDetails(Color pixel, BufferedImage patch, SmartEnhanceConfig config) {
        // 使用拉普拉斯算子增强细节
        int width = patch.getWidth();
        int height = patch.getHeight();
        int centerX = width / 2;
        int centerY = height / 2;

        if (centerX > 0 && centerX < width - 1 && centerY > 0 && centerY < height - 1) {
            // 计算拉普拉斯响应
            int laplacian = 0;
            laplacian += -1 * getGrayValue(patch, centerX-1, centerY-1);
            laplacian += -1 * getGrayValue(patch, centerX, centerY-1);
            laplacian += -1 * getGrayValue(patch, centerX+1, centerY-1);
            laplacian += -1 * getGrayValue(patch, centerX-1, centerY);
            laplacian +=  8 * getGrayValue(patch, centerX, centerY);
            laplacian += -1 * getGrayValue(patch, centerX+1, centerY);
            laplacian += -1 * getGrayValue(patch, centerX-1, centerY+1);
            laplacian += -1 * getGrayValue(patch, centerX, centerY+1);
            laplacian += -1 * getGrayValue(patch, centerX+1, centerY+1);

            // 根据拉普拉斯响应增强细节
            float detailEnhancement = 1.0f + (laplacian / 255.0f) * 0.2f;

            int r = clamp((int) (pixel.getRed() * detailEnhancement));
            int g = clamp((int) (pixel.getGreen() * detailEnhancement));
            int b = clamp((int) (pixel.getBlue() * detailEnhancement));

            return new Color(r, g, b);
        }

        return pixel;
    }

    private float calculateBaseWeight(Color orig, Color enhanced, SmartEnhanceConfig config) {
        // 计算原始和增强图像之间的差异
        int diffR = Math.abs(orig.getRed() - enhanced.getRed());
        int diffG = Math.abs(orig.getGreen() - enhanced.getGreen());
        int diffB = Math.abs(orig.getBlue() - enhanced.getBlue());
        float avgDiff = (diffR + diffG + diffB) / (3.0f * 255.0f);

        // 差异越大，权重越小（避免过度增强）
        return 0.8f * (1.0f - avgDiff);
    }

    private float calculateTargetWeight(Color orig, Color enhanced, SmartEnhanceConfig config) {
        // 计算增强效果
        int diffR = Math.abs(orig.getRed() - enhanced.getRed());
        int diffG = Math.abs(orig.getGreen() - enhanced.getGreen());
        int diffB = Math.abs(orig.getBlue() - enhanced.getBlue());
        float avgDiff = (diffR + diffG + diffB) / (3.0f * 255.0f);

        // 增强效果越大，权重越大
        return 0.2f + 0.6f * avgDiff;
    }

    private BufferedImage optimizeColorBalance(BufferedImage image, SmartEnhanceConfig config) {
        int width = image.getWidth();
        int height = image.getHeight();

        // 计算各通道平均值
        long sumR = 0, sumG = 0, sumB = 0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Color pixel = new Color(image.getRGB(x, y));
                sumR += pixel.getRed();
                sumG += pixel.getGreen();
                sumB += pixel.getBlue();
            }
        }

        float avgR = sumR / (float) (width * height);
        float avgG = sumG / (float) (width * height);
        float avgB = sumB / (float) (width * height);
        float avgGray = (avgR + avgG + avgB) / 3.0f;

        // 计算平衡因子
        float factorR = avgGray / Math.max(avgR, 1);
        float factorG = avgGray / Math.max(avgG, 1);
        float factorB = avgGray / Math.max(avgB, 1);

        BufferedImage balanced = new BufferedImage(width, height, image.getType());

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Color pixel = new Color(image.getRGB(x, y));
                int r = clamp((int) (pixel.getRed() * factorR));
                int g = clamp((int) (pixel.getGreen() * factorG));
                int b = clamp((int) (pixel.getBlue() * factorB));
                balanced.setRGB(x, y, new Color(r, g, b).getRGB());
            }
        }

        return balanced;
    }

    private BufferedImage lightNoiseReduction(BufferedImage image, SmartEnhanceConfig config) {
        // 使用轻度高斯模糊降噪
        return gaussianBlur(image, 0.5f);
    }

    private BufferedImage optimizeGamma(BufferedImage image, SmartEnhanceConfig config) {
        int width = image.getWidth();
        int height = image.getHeight();
        float gamma = 1.1f; // 轻微的伽马校正
        float invGamma = 1.0f / gamma;

        BufferedImage corrected = new BufferedImage(width, height, image.getType());

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Color pixel = new Color(image.getRGB(x, y));

                int r = clamp((int) (255 * Math.pow(pixel.getRed() / 255.0, invGamma)));
                int g = clamp((int) (255 * Math.pow(pixel.getGreen() / 255.0, invGamma)));
                int b = clamp((int) (255 * Math.pow(pixel.getBlue() / 255.0, invGamma)));

                corrected.setRGB(x, y, new Color(r, g, b).getRGB());
            }
        }

        return corrected;
    }

    private BufferedImage optimizeContrastForClarity(BufferedImage image, SmartEnhanceConfig config) {
        int width = image.getWidth();
        int height = image.getHeight();

        // 计算直方图
        int[] histogram = new int[256];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Color pixel = new Color(image.getRGB(x, y));
                int gray = (pixel.getRed() + pixel.getGreen() + pixel.getBlue()) / 3;
                histogram[gray]++;
            }
        }

        // 计算累积分布函数
        int totalPixels = width * height;
        int[] cdf = new int[256];
        cdf[0] = histogram[0];
        for (int i = 1; i < 256; i++) {
            cdf[i] = cdf[i-1] + histogram[i];
        }

        // 找到非零的最小和最大值
        int min = 0, max = 255;
        for (int i = 0; i < 256; i++) {
            if (cdf[i] > 0) {
                min = i;
                break;
            }
        }
        for (int i = 255; i >= 0; i--) {
            if (cdf[i] < totalPixels) {
                max = i;
                break;
            }
        }

        // 应用对比度拉伸
        BufferedImage enhanced = new BufferedImage(width, height, image.getType());
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Color pixel = new Color(image.getRGB(x, y));

                int r = clamp((pixel.getRed() - min) * 255 / Math.max(max - min, 1));
                int g = clamp((pixel.getGreen() - min) * 255 / Math.max(max - min, 1));
                int b = clamp((pixel.getBlue() - min) * 255 / Math.max(max - min, 1));

                enhanced.setRGB(x, y, new Color(r, g, b).getRGB());
            }
        }

        return enhanced;
    }

    // 辅助方法
    private int getGrayValue(BufferedImage image, int x, int y) {
        if (x < 0 || x >= image.getWidth() || y < 0 || y >= image.getHeight()) {
            return 0;
        }
        Color color = new Color(image.getRGB(x, y));
        return (color.getRed() + color.getGreen() + color.getBlue()) / 3;
    }


    private byte[] encodeWithBestQuality(BufferedImage image, SmartEnhanceConfig config) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", baos); // 使用PNG保持质量
        return baos.toByteArray();
    }

    // Base64相关方法
    private boolean isBase64Image(byte[] imageData) {
        if (imageData == null) return false;
        try {
            String dataStr = new String(imageData);
            return dataStr.startsWith(BASE64_PREFIX);
        } catch (Exception e) { return false; }
    }

    private byte[] decodeBase64Image(byte[] base64Data) {
        try {
            String base64Str = new String(base64Data);
            String pureBase64 = base64Str.contains("base64,") ?
                base64Str.split("base64,")[1] : base64Str;
            return Base64.getDecoder().decode(pureBase64);
        } catch (Exception e) {
            throw new IllegalArgumentException("Base64解码失败", e);
        }
    }
}

class ImageAnalysisResult {
    boolean hasStrongEdges;
    boolean isNoisy;
    boolean isBlurry;
}

class TargetDetectionResult {
    BufferedImage mask;
    int targetCount;
}

class RegionAnalysis {
    public double stdDev;
    public double mean;
    public double skewness;
    public double kurtosis;
    public float contrast;
    public int size;
    // 区域分析结果
}
