package org.td.message.ffmpeg.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.config.ConservativeEnhanceConfig;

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
 * @description : 针对小目标检测的增强
 * @since : 2025-09-27
 */
@Slf4j
@Component
public class SmallTargetEnhancementProcessor {

    private static final String BASE64_PREFIX = "data:image";

    /**
     * 保守清晰度增强（保持原画质）
     */
    public byte[] enhanceClarityConservatively(byte[] imageData) throws Exception {
        ConservativeEnhanceConfig config = ConservativeEnhanceConfig.builder()
            .build();
        return enhanceClarityConservatively(imageData, config);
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
            SmallTargetEnhancementProcessor processor = new SmallTargetEnhancementProcessor();
            byte[] bytes = processor.enhanceClarityConservatively(fileContent);
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public byte[] enhanceClarityConservatively(byte[] imageData, ConservativeEnhanceConfig config) throws Exception {
        if (imageData == null || imageData.length == 0) {
            throw new IllegalArgumentException("图像数据不能为空");
        }

        // 检测是否为Base64
        boolean isBase64 = isBase64Image(imageData);
        byte[] imageBytes = isBase64 ? decodeBase64Image(imageData) : imageData;

        // 保守处理：尽量保持原画质
        return processConservatively(imageBytes, config);
    }

    /**
     * 保守处理流程：最大限度保持原画质
     */
    private byte[] processConservatively(byte[] imageBytes, ConservativeEnhanceConfig config) throws Exception {
        ByteArrayInputStream bais = new ByteArrayInputStream(imageBytes);
        BufferedImage originalImage = ImageIO.read(bais);

        if (originalImage == null) {
            throw new IllegalArgumentException("无法解码图像数据");
        }

        log.debug("开始保守清晰度增强，原始尺寸: {}x{}",
            originalImage.getWidth(), originalImage.getHeight());

        // 1. 首先保存原始图像质量信息
        ImageQualityInfo originalQuality = analyzeImageQuality(originalImage);

        BufferedImage processedImage = originalImage;

        // 2. 轻度清晰度增强（可选）
        if (config.isEnableMildSharpening()) {
            processedImage = applyMildSharpening(processedImage, config);
            log.debug("轻度锐化完成");
        }

        // 3. 智能对比度微调（可选）
        if (config.isEnableSmartContrast()) {
            processedImage = adjustSmartContrast(processedImage, config);
            log.debug("智能对比度调整完成");
        }

        // 4. 高频细节保护（可选）
        if (config.isEnableDetailPreservation()) {
            processedImage = preserveHighFrequencyDetails(processedImage, config);
            log.debug("高频细节保护完成");
        }

        // 5. 质量验证：确保处理后的图像质量不低于原始
        ImageQualityInfo processedQuality = analyzeImageQuality(processedImage);
        if (!isQualityAcceptable(originalQuality, processedQuality, config)) {
            log.warn("图像质量下降，恢复使用原始图像");
            processedImage = originalImage; // 恢复原始图像
        }

        log.debug("保守清晰度增强完成");

        // 使用原始编码参数输出，保持最大质量
        return encodeWithOriginalQuality(processedImage, imageBytes, config);
    }

    /**
     * 分析图像质量信息
     */
    private ImageQualityInfo analyzeImageQuality(BufferedImage image) {
        ImageQualityInfo info = new ImageQualityInfo();

        // 计算图像锐度（通过梯度）
        info.sharpness = calculateImageSharpness(image);

        // 计算对比度
        info.contrast = calculateImageContrast(image);

        // 计算噪声水平
        info.noiseLevel = estimateNoiseLevel(image);

        // 计算色彩丰富度
        info.colorRichness = calculateColorRichness(image);

        log.debug("图像质量分析 - 锐度: {:.3f}, 对比度: {:.3f}, 噪声: {:.3f}, 色彩: {:.3f}",
            info.sharpness, info.contrast, info.noiseLevel, info.colorRichness);

        return info;
    }

    /**
     * 计算图像锐度（基于梯度）
     */
    private float calculateImageSharpness(BufferedImage image) {
        BufferedImage grayImage = toGrayScale(image);
        float totalGradient = 0;
        int pixelCount = 0;

        // 使用Sobel算子计算梯度
        for (int y = 1; y < grayImage.getHeight() - 1; y++) {
            for (int x = 1; x < grayImage.getWidth() - 1; x++) {
                int gx = 0, gy = 0;

                // 3x3 Sobel卷积
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int pixel = new Color(grayImage.getRGB(x + dx, y + dy)).getRed();
                        gx += pixel * getSobelX(dx, dy);
                        gy += pixel * getSobelY(dx, dy);
                    }
                }

                float gradient = (float) Math.sqrt(gx * gx + gy * gy);
                totalGradient += gradient;
                pixelCount++;
            }
        }

        return totalGradient / (pixelCount * 255.0f); // 归一化到0-1
    }

    private int getSobelX(int dx, int dy) {
        int[][] sobelX = {{-1, 0, 1}, {-2, 0, 2}, {-1, 0, 1}};
        return sobelX[dy + 1][dx + 1];
    }

    private int getSobelY(int dx, int dy) {
        int[][] sobelY = {{-1, -2, -1}, {0, 0, 0}, {1, 2, 1}};
        return sobelY[dy + 1][dx + 1];
    }

    /**
     * 计算图像对比度
     */
    private float calculateImageContrast(BufferedImage image) {
        // 计算灰度直方图
        int[] histogram = new int[256];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                Color color = new Color(image.getRGB(x, y));
                int gray = (color.getRed() + color.getGreen() + color.getBlue()) / 3;
                histogram[gray]++;
            }
        }

        // 找到5%和95%分位数
        int totalPixels = image.getWidth() * image.getHeight();
        int lowThreshold = (int) (totalPixels * 0.05);
        int highThreshold = (int) (totalPixels * 0.95);

        int lowValue = findPercentile(histogram, lowThreshold);
        int highValue = findPercentile(histogram, highThreshold);

        return (highValue - lowValue) / 255.0f;
    }

    private int findPercentile(int[] histogram, int threshold) {
        int count = 0;
        for (int i = 0; i < histogram.length; i++) {
            count += histogram[i];
            if (count >= threshold) {
                return i;
            }
        }
        return 255;
    }

    /**
     * 估计噪声水平
     */
    private float estimateNoiseLevel(BufferedImage image) {
        BufferedImage grayImage = toGrayScale(image);
        float totalVariation = 0;
        int count = 0;

        // 计算局部方差
        for (int y = 1; y < grayImage.getHeight() - 1; y++) {
            for (int x = 1; x < grayImage.getWidth() - 1; x++) {
                int center = new Color(grayImage.getRGB(x, y)).getRed();
                int sum = 0;
                int sumSq = 0;
                int neighbors = 0;

                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int pixel = new Color(grayImage.getRGB(x + dx, y + dy)).getRed();
                        sum += pixel;
                        sumSq += pixel * pixel;
                        neighbors++;
                    }
                }

                float mean = sum / (float) neighbors;
                float variance = (sumSq - sum * mean) / neighbors;
                totalVariation += variance;
                count++;
            }
        }

        return (float) Math.sqrt(totalVariation / count) / 255.0f;
    }

    /**
     * 计算色彩丰富度
     */
    private float calculateColorRichness(BufferedImage image) {
        // 计算颜色种类（简化版）
        int uniqueColors = 0;
        boolean[] colorExists = new boolean[1 << 18]; // 6-bit per channel

        for (int y = 0; y < image.getHeight(); y += 2) { // 采样计算
            for (int x = 0; x < image.getWidth(); x += 2) {
                Color color = new Color(image.getRGB(x, y));
                int colorKey = ((color.getRed() >> 2) << 12) |
                    ((color.getGreen() >> 2) << 6) |
                    (color.getBlue() >> 2);

                if (!colorExists[colorKey]) {
                    colorExists[colorKey] = true;
                    uniqueColors++;
                }
            }
        }

        int maxPossibleColors = (image.getWidth() * image.getHeight()) / 4;
        return Math.min(1.0f, uniqueColors / (float) maxPossibleColors);
    }

    /**
     * 应用轻度锐化
     */
    private BufferedImage applyMildSharpening(BufferedImage image, ConservativeEnhanceConfig config) {
        // 使用非常保守的锐化核
        float sharpenAmount = config.getSharpeningStrength() * 0.3f; // 进一步降低强度

        float[] sharpenKernel = {
            0.0f, -0.05f * sharpenAmount, 0.0f,
            -0.05f * sharpenAmount, 1.0f + 0.2f * sharpenAmount, -0.05f * sharpenAmount,
            0.0f, -0.05f * sharpenAmount, 0.0f
        };

        Kernel kernel = new Kernel(3, 3, sharpenKernel);
        ConvolveOp convolveOp = new ConvolveOp(kernel, ConvolveOp.EDGE_NO_OP, null);

        BufferedImage sharpened = convolveOp.filter(image, null);

        // 与原图混合，保留大部分原始质量
        return blendImages(image, sharpened, 0.3f); // 70%原图 + 30%锐化
    }

    /**
     * 智能对比度调整
     */
    private BufferedImage adjustSmartContrast(BufferedImage image, ConservativeEnhanceConfig config) {
        // 非常保守的对比度调整
        float adjustStrength = config.getContrastAdjustStrength() * 0.2f;

        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());

        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                Color original = new Color(image.getRGB(x, y));

                // 轻度S曲线对比度调整
                int r = adjustCurve(original.getRed(), adjustStrength);
                int g = adjustCurve(original.getGreen(), adjustStrength);
                int b = adjustCurve(original.getBlue(), adjustStrength);

                result.setRGB(x, y, new Color(r, g, b).getRGB());
            }
        }

        // 与原图混合
        return blendImages(image, result, 0.2f); // 80%原图 + 20%调整
    }

    private int adjustCurve(int value, float strength) {
        double normalized = value / 255.0;
        double adjusted;

        if (normalized < 0.5) {
            adjusted = normalized * (1.0 - strength * 0.1);
        } else {
            adjusted = 1.0 - (1.0 - normalized) * (1.0 - strength * 0.1);
        }

        return (int) (adjusted * 255);
    }

    /**
     * 高频细节保护
     */
    private BufferedImage preserveHighFrequencyDetails(BufferedImage image, ConservativeEnhanceConfig config) {
        // 主要目的是保护而非增强
        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());

        // 复制原图
        Graphics2D g = result.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();

        // 对明显的高频区域进行轻微保护性增强
        for (int y = 1; y < image.getHeight() - 1; y++) {
            for (int x = 1; x < image.getWidth() - 1; x++) {
                int gradient = calculateLocalGradient(image, x, y);

                if (gradient > 50) { // 只对明显边缘进行处理
                    Color original = new Color(image.getRGB(x, y));
                    // 非常轻微的边缘增强
                    int enhanced = Math.min(255, original.getRed() + 2);
                    result.setRGB(x, y, new Color(enhanced, enhanced, enhanced).getRGB());
                }
            }
        }

        return result;
    }

    private int calculateLocalGradient(BufferedImage image, int x, int y) {
        Color center = new Color(image.getRGB(x, y));
        int centerGray = (center.getRed() + center.getGreen() + center.getBlue()) / 3;

        int maxDiff = 0;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dy == 0) continue;
                Color neighbor = new Color(image.getRGB(x + dx, y + dy));
                int neighborGray = (neighbor.getRed() + neighbor.getGreen() + neighbor.getBlue()) / 3;
                maxDiff = Math.max(maxDiff, Math.abs(centerGray - neighborGray));
            }
        }

        return maxDiff;
    }

    /**
     * 质量验证
     */
    private boolean isQualityAcceptable(ImageQualityInfo original, ImageQualityInfo processed,
                                        ConservativeEnhanceConfig config) {
        // 锐度不应显著下降
        if (processed.sharpness < original.sharpness * 0.95f) {
            log.warn("锐度下降: {:.3f} -> {:.3f}", original.sharpness, processed.sharpness);
            return false;
        }

        // 噪声不应显著增加
        if (processed.noiseLevel > original.noiseLevel * 1.2f) {
            log.warn("噪声增加: {:.3f} -> {:.3f}", original.noiseLevel, processed.noiseLevel);
            return false;
        }

        // 色彩丰富度不应显著下降
        if (processed.colorRichness < original.colorRichness * 0.9f) {
            log.warn("色彩丰富度下降: {:.3f} -> {:.3f}", original.colorRichness, processed.colorRichness);
            return false;
        }

        return true;
    }

    /**
     * 使用原始质量编码
     */
    private byte[] encodeWithOriginalQuality(BufferedImage image, byte[] originalBytes,
                                             ConservativeEnhanceConfig config) throws Exception {
        // 尝试检测原始图像的格式和质量
        String format = detectOriginalFormat(originalBytes);
        float quality = detectOriginalQuality(originalBytes);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        if ("JPEG".equalsIgnoreCase(format)) {
            // 使用检测到的原始质量或配置质量
            float finalQuality = Math.max(quality, config.getOutputQuality());

            javax.imageio.plugins.jpeg.JPEGImageWriteParam jpegParams =
                new javax.imageio.plugins.jpeg.JPEGImageWriteParam(null);
            jpegParams.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
            jpegParams.setCompressionQuality(finalQuality);

            var writer = ImageIO.getImageWritersByFormatName("JPEG").next();
            try (var ios = javax.imageio.ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                writer.write(null, new javax.imageio.IIOImage(image, null, null), jpegParams);
            }
            writer.dispose();
        } else {
            // PNG或其他格式，使用无损编码
            ImageIO.write(image, "PNG", baos);
        }

        log.debug("编码完成，格式: {}, 质量: {:.2f}", format, quality);
        return baos.toByteArray();
    }

    private String detectOriginalFormat(byte[] originalBytes) {
        // 简单的格式检测
        if (originalBytes.length > 2) {
            if (originalBytes[0] == (byte) 0xFF && originalBytes[1] == (byte) 0xD8) {
                return "JPEG";
            } else if (originalBytes[0] == (byte) 0x89 && originalBytes[1] == (byte) 0x50) {
                return "PNG";
            }
        }
        return "JPEG"; // 默认
    }

    private float detectOriginalQuality(byte[] originalBytes) {
        // 简化质量检测（实际需要更复杂的分析）
        return 0.9f; // 保守估计
    }

    // 辅助方法
    private BufferedImage toGrayScale(BufferedImage image) {
        BufferedImage gray = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics g = gray.getGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return gray;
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

    private int clamp(int value) {
        return Math.min(255, Math.max(0, value));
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
    /**
     * 图像质量信息类
     */
    static class ImageQualityInfo {
        float sharpness;      // 锐度 (0-1)
        float contrast;       // 对比度 (0-1)
        float noiseLevel;     // 噪声水平 (0-1)
        float colorRichness;  // 色彩丰富度 (0-1)
    }
}
