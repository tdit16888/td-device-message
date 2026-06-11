package org.td.message.ffmpeg.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.td.message.ffmpeg.config.HighQualityConfig;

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
 * @description : 高质量剪裁
 * @since : 2025-09-27
 */
@Slf4j
@Component
public class HighQualityImageProcessor {

    private static final String BASE64_PREFIX = "data:image";

    /**
     * 高质量处理图像（保持清晰度）
     */
    public byte[] processImageHighQuality(byte[] imageData) throws Exception {
        HighQualityConfig config = HighQualityConfig.builder()
            .enableCrop(true)
            .cropRatio(0.85)          // 轻微剪裁，保留更多内容
            .enableSharpening(true)
            .sharpnessLevel(2)        // 中度锐化
            .outputQuality(0.98f)     // 极高输出质量
            .outputFormat("JPEG")     // 或使用"PNG"获得无损质量
            .build();
        return processImageHighQuality(imageData, config);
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
            HighQualityImageProcessor processor = new HighQualityImageProcessor();
            byte[] bytes = processor.processImageHighQuality(fileContent);
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 高质量处理图像（自定义配置）
     */
    public byte[] processImageHighQuality(byte[] imageData, HighQualityConfig config) throws Exception {
        if (imageData == null || imageData.length == 0) {
            throw new IllegalArgumentException("图像数据不能为空");
        }

        // 检测并解码Base64
        boolean isBase64 = isBase64Image(imageData);
        byte[] imageBytes = isBase64 ? decodeBase64Image(imageData) : imageData;

        // 高质量处理
        return processWithHighQuality(imageBytes, config);
    }

    /**
     * 高质量图像处理核心方法
     */
    private byte[] processWithHighQuality(byte[] imageBytes, HighQualityConfig config) throws Exception {
        ByteArrayInputStream bais = new ByteArrayInputStream(imageBytes);
        BufferedImage originalImage = ImageIO.read(bais);

        if (originalImage == null) {
            throw new IllegalArgumentException("无法解码图像数据");
        }

        int originalWidth = originalImage.getWidth();
        int originalHeight = originalImage.getHeight();

        //log.debug("原始图像尺寸: {}x{}", originalWidth, originalHeight);

        BufferedImage processedImage = originalImage;

        // 1. 高质量剪裁
        if (config.isEnableCrop()) {
            processedImage = highQualityCrop(processedImage, config.getCropRatio());
//            log.debug("高质量剪裁完成: {}x{} -> {}x{}",
//                originalWidth, originalHeight,
//                processedImage.getWidth(), processedImage.getHeight());
        }

        // 2. 高质量缩放（仅在必要时）
        if (config.isEnableResize() && shouldResize(processedImage, config)) {
            processedImage = highQualityResize(processedImage, config.getTargetWidth(), config.getTargetHeight());
           // log.debug("高质量缩放完成: {}x{}", processedImage.getWidth(), processedImage.getHeight());
        }

        // 3. 高质量锐化（增强清晰度）
        if (config.isEnableSharpening()) {
            processedImage = highQualitySharpen(processedImage, config.getSharpnessLevel());
            //log.debug("高质量锐化完成");
        }

        // 4. 超分辨率增强（可选）
        if (config.isEnableSuperResolution()) {
            processedImage = enhanceSuperResolution(processedImage, config.getUpscaleFactor());
            //log.debug("超分辨率增强完成");
        }

        //log.debug("最终图像尺寸: {}x{}", processedImage.getWidth(), processedImage.getHeight());

        // 高质量编码输出
        return encodeHighQuality(processedImage, config);
    }

    /**
     * 高质量中心剪裁（保持清晰度）
     */
    public BufferedImage highQualityCrop(BufferedImage image, double ratio) {
        if (ratio >= 1.0 || ratio <= 0) {
            return image;
        }

        int width = image.getWidth();
        int height = image.getHeight();

        // 计算剪裁尺寸（保持宽高比）
        int newWidth = (int) (width * ratio);
        int newHeight = (int) (height * ratio);

        // 确保偶数尺寸（某些编码器偏好偶数）
        if (newWidth % 2 != 0) newWidth--;
        if (newHeight % 2 != 0) newHeight--;

        // 计算剪裁区域（中心区域）
        int x = (width - newWidth) / 2;
        int y = (height - newHeight) / 2;

        // 创建高质量目标图像
        BufferedImage croppedImage = createHighQualityImage(newWidth, newHeight, image.getType());

        Graphics2D g = croppedImage.createGraphics();

        // 设置最高质量的渲染参数
        setHighestQualityRenderingHints(g);

        // 使用高质量绘制
        g.drawImage(image, 0, 0, newWidth, newHeight, x, y, x + newWidth, y + newHeight, null);
        g.dispose();

        return croppedImage;
    }

    /**
     * 高质量图像缩放
     */
    public BufferedImage highQualityResize(BufferedImage image, int targetWidth, int targetHeight) {
        if (image.getWidth() == targetWidth && image.getHeight() == targetHeight) {
            return image;
        }

        // 创建高质量目标图像
        BufferedImage resizedImage = createHighQualityImage(targetWidth, targetHeight, image.getType());
        Graphics2D g = resizedImage.createGraphics();

        // 设置最高质量的渲染参数
        setHighestQualityRenderingHints(g);

        // 使用高质量缩放算法
        g.drawImage(image, 0, 0, targetWidth, targetHeight, null);
        g.dispose();

        return resizedImage;
    }

    /**
     * 高质量锐化处理
     */
    public BufferedImage highQualitySharpen(BufferedImage image, int sharpnessLevel) {
        // 根据锐化级别选择不同的卷积核
        float[] sharpenKernel = getSharpenKernel(sharpnessLevel);

        BufferedImage sharpenedImage = createHighQualityImage(image.getWidth(), image.getHeight(), image.getType());
        Graphics2D g = sharpenedImage.createGraphics();
        setHighestQualityRenderingHints(g);

        // 应用锐化滤镜
        Kernel kernel = new Kernel(3, 3, sharpenKernel);
        ConvolveOp convolveOp = new ConvolveOp(kernel, ConvolveOp.EDGE_NO_OP, null);
        BufferedImage tempImage = convolveOp.filter(image, null);

        g.drawImage(tempImage, 0, 0, null);
        g.dispose();

        return sharpenedImage;
    }

    /**
     * 超分辨率增强（模拟）
     */
    public BufferedImage enhanceSuperResolution(BufferedImage image, float upscaleFactor) {
        if (upscaleFactor <= 1.0f) {
            return image;
        }

        int newWidth = (int) (image.getWidth() * upscaleFactor);
        int newHeight = (int) (image.getHeight() * upscaleFactor);

        // 使用高质量缩放模拟超分辨率
        return highQualityResize(image, newWidth, newHeight);
    }

    /**
     * 创建高质量BufferedImage
     */
    private BufferedImage createHighQualityImage(int width, int height, int imageType) {
        // 使用ARGB格式获得更好的质量
        int bestType = (imageType == BufferedImage.TYPE_BYTE_INDEXED ||
            imageType == BufferedImage.TYPE_BYTE_BINARY) ?
            BufferedImage.TYPE_INT_ARGB : imageType;

        return new BufferedImage(width, height, bestType);
    }

    /**
     * 设置最高质量的渲染参数
     */
    private void setHighestQualityRenderingHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_DITHERING, RenderingHints.VALUE_DITHER_ENABLE);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    /**
     * 获取不同级别的锐化卷积核
     */
    private float[] getSharpenKernel(int level) {
        switch (level) {
            case 1: // 轻度锐化
                return new float[] {
                    0.0f, -0.1f, 0.0f,
                    -0.1f, 1.4f, -0.1f,
                    0.0f, -0.1f, 0.0f
                };
            case 2: // 中度锐化
                return new float[] {
                    0.0f, -0.2f, 0.0f,
                    -0.2f, 1.8f, -0.2f,
                    0.0f, -0.2f, 0.0f
                };
            case 3: // 强度锐化
                return new float[] {
                    -0.1f, -0.3f, -0.1f,
                    -0.3f, 2.2f, -0.3f,
                    -0.1f, -0.3f, -0.1f
                };
            default: // 默认中度锐化
                return new float[] {
                    0.0f, -0.2f, 0.0f,
                    -0.2f, 1.8f, -0.2f,
                    0.0f, -0.2f, 0.0f
                };
        }
    }

    /**
     * 高质量编码输出
     */
    private byte[] encodeHighQuality(BufferedImage image, HighQualityConfig config) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        // 根据格式选择不同的编码参数
        if ("JPEG".equalsIgnoreCase(config.getOutputFormat())) {
            // 使用JPEG高质量编码
            javax.imageio.plugins.jpeg.JPEGImageWriteParam jpegParams =
                new javax.imageio.plugins.jpeg.JPEGImageWriteParam(null);
            jpegParams.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
            jpegParams.setCompressionQuality(config.getOutputQuality());

            var writer = ImageIO.getImageWritersByFormatName("JPEG").next();
            try (var ios = javax.imageio.ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                writer.write(null, new javax.imageio.IIOImage(image, null, null), jpegParams);
            }
            writer.dispose();
        } else if ("PNG".equalsIgnoreCase(config.getOutputFormat())) {
            // PNG格式（无损）
            ImageIO.write(image, "PNG", baos);
        } else {
            // 默认使用PNG保证质量
            ImageIO.write(image, "PNG", baos);
        }

        return baos.toByteArray();
    }

    // 原有的工具方法保持不变
    private boolean isBase64Image(byte[] imageData) {
        if (imageData == null) return false;
        try {
            String dataStr = new String(imageData);
            return dataStr.startsWith(BASE64_PREFIX);
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] decodeBase64Image(byte[] base64Data) {
        try {
            String base64Str = new String(base64Data);
            String pureBase64 = extractPureBase64(base64Str);
            return Base64.getDecoder().decode(pureBase64);
        } catch (Exception e) {
            throw new IllegalArgumentException("Base64解码失败", e);
        }
    }

    private String extractPureBase64(String base64Data) {
        if (base64Data.contains("base64,")) {
            return base64Data.split("base64,")[1];
        }
        return base64Data;
    }

    private boolean shouldResize(BufferedImage image, HighQualityConfig config) {
        return config.hasTargetSize() &&
            (image.getWidth() != config.getTargetWidth() ||
                image.getHeight() != config.getTargetHeight());
    }
}
