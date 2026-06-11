package org.td.message.ffmpeg.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * FFmpeg 智能定位器
 * <p>自动检测系统中可用的 FFmpeg/FFprobe 可执行文件路径</p>
 * <p>检测优先级：</p>
 * <ol>
 *   <li>手动指定的路径（通过配置）</li>
 *   <li>系统环境变量 PATH</li>
 *   <li>常见安装路径</li>
 *   <li>JavaCPP 绑定的 FFmpeg（如果可用）</li>
 * </ol>
 *
 * @author : Zhang Hong Yang
 * @since : 2025-08-28
 */
@Slf4j
public final class FFmpegLocator {

    private static final String OS_NAME = System.getProperty("os.name", "").toLowerCase();
    private static final boolean IS_WINDOWS = OS_NAME.contains("win");
    private static final boolean IS_LINUX = OS_NAME.contains("linux") || OS_NAME.contains("nux");
    private static final boolean IS_MAC = OS_NAME.contains("mac");

    // 缓存检测结果
    private static volatile String cachedFfmpegPath = null;
    private static volatile String cachedFfprobePath = null;
    private static volatile String cachedVersion = null;

    private FFmpegLocator() {
        // 工具类，禁止实例化
    }

    /**
     * 定位 FFmpeg 可执行文件
     *
     * @param configuredPath 配置文件中指定的路径（可为空）
     * @return FFmpeg 可执行文件的绝对路径
     * @throws IllegalStateException 如果找不到可用的 FFmpeg
     */
    public static String locateFfmpeg(String configuredPath) {
        if (cachedFfmpegPath != null) {
            return cachedFfmpegPath;
        }

        // 1. 优先使用配置的路径
        if (StringUtils.hasText(configuredPath)) {
            Optional<String> validated = validateExecutable(configuredPath, "ffmpeg");
            if (validated.isPresent()) {
                cachedFfmpegPath = validated.get();
                log.info("使用配置的 FFmpeg 路径: {}", cachedFfmpegPath);
                return cachedFfmpegPath;
            }
            log.warn("配置的 FFmpeg 路径无效: {}", configuredPath);
        }

        // 2. 从系统 PATH 查找
        Optional<String> fromPath = findInPath("ffmpeg");
        if (fromPath.isPresent()) {
            cachedFfmpegPath = fromPath.get();
            log.info("从系统 PATH 找到 FFmpeg: {}", cachedFfmpegPath);
            return cachedFfmpegPath;
        }

        // 3. 从常见安装路径查找
        Optional<String> fromCommon = findInCommonPaths("ffmpeg");
        if (fromCommon.isPresent()) {
            cachedFfmpegPath = fromCommon.get();
            log.info("从常见路径找到 FFmpeg: {}", cachedFfmpegPath);
            return cachedFfmpegPath;
        }

        // 4. 尝试使用 JavaCPP 绑定
        Optional<String> fromJavacpp = findFromJavacpp();
        if (fromJavacpp.isPresent()) {
            cachedFfmpegPath = fromJavacpp.get();
            log.info("使用 JavaCPP 绑定的 FFmpeg: {}", cachedFfmpegPath);
            return cachedFfmpegPath;
        }

        throw new IllegalStateException(
            "无法找到可用的 FFmpeg，请确保已安装 FFmpeg 并配置正确的路径。" +
            "支持的安装方式：\n" +
            "  - Windows: 从 https://ffmpeg.org/download.html 下载并添加到 PATH\n" +
            "  - Linux: sudo apt install ffmpeg 或 sudo yum install ffmpeg\n" +
            "  - macOS: brew install ffmpeg\n" +
            "  - Docker: 确保容器内安装了 ffmpeg\n" +
            "  - Maven: 使用 ffmpeg-platform 依赖"
        );
    }

    /**
     * 定位 FFprobe 可执行文件
     *
     * @param configuredPath 配置文件中指定的路径（可为空）
     * @return FFprobe 可执行文件的绝对路径，如果找不到返回 null
     */
    public static String locateFfprobe(String configuredPath) {
        if (cachedFfprobePath != null) {
            return cachedFfprobePath;
        }

        // 1. 优先使用配置的路径
        if (StringUtils.hasText(configuredPath)) {
            Optional<String> validated = validateExecutable(configuredPath, "ffprobe");
            if (validated.isPresent()) {
                cachedFfprobePath = validated.get();
                return cachedFfprobePath;
            }
        }

        // 2. 从系统 PATH 查找
        Optional<String> fromPath = findInPath("ffprobe");
        if (fromPath.isPresent()) {
            cachedFfprobePath = fromPath.get();
            return cachedFfprobePath;
        }

        // 3. 从常见安装路径查找
        Optional<String> fromCommon = findInCommonPaths("ffprobe");
        if (fromCommon.isPresent()) {
            cachedFfprobePath = fromCommon.get();
            return cachedFfprobePath;
        }

        // 4. 基于 ffmpeg 路径推断
        if (cachedFfmpegPath != null && !isJavacppBinding(cachedFfmpegPath)) {
            String ffprobePath = cachedFfmpegPath.replace("ffmpeg", "ffprobe");
            Optional<String> validated = validateExecutable(ffprobePath, "ffprobe");
            if (validated.isPresent()) {
                cachedFfprobePath = validated.get();
                return cachedFfprobePath;
            }
        }

        log.warn("无法找到 FFprobe，将使用 FFmpeg 进行流验证");
        return null;
    }

    /**
     * 从系统 PATH 环境变量查找可执行文件
     */
    private static Optional<String> findInPath(String executable) {
        String execName = IS_WINDOWS ? executable + ".exe" : executable;

        try {
            ProcessBuilder pb = new ProcessBuilder(IS_WINDOWS ? "where" : "which", execName);
            pb.redirectErrorStream(true);
            Process process = pb.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String path = reader.readLine();
                if (process.waitFor(5, TimeUnit.SECONDS) && StringUtils.hasText(path)) {
                    return validateExecutable(path.trim(), executable);
                }
            }
            process.destroyForcibly();
        } catch (Exception e) {
            log.debug("从 PATH 查找 {} 失败: {}", executable, e.getMessage());
        }

        return Optional.empty();
    }

    /**
     * 从常见安装路径查找
     */
    private static Optional<String> findInCommonPaths(String executable) {
        String execName = IS_WINDOWS ? executable + ".exe" : executable;
        List<String> searchPaths = getCommonSearchPaths();

        for (String searchPath : searchPaths) {
            if (!StringUtils.hasText(searchPath)) {
                continue;
            }
            Path fullPath = Paths.get(searchPath, execName);
            Optional<String> validated = validateExecutable(fullPath.toString(), executable);
            if (validated.isPresent()) {
                return validated;
            }
        }

        return Optional.empty();
    }

    /**
     * 获取常见搜索路径
     */
    private static List<String> getCommonSearchPaths() {
        List<String> paths = new ArrayList<>();

        if (IS_WINDOWS) {
            // Windows 常见路径
            paths.add("C:\\ffmpeg\\bin");
            paths.add("C:\\Program Files\\ffmpeg\\bin");
            paths.add("C:\\Program Files (x86)\\ffmpeg\\bin");
            addEnvPath(paths, "LOCALAPPDATA", "\\ffmpeg\\bin");
            addEnvPath(paths, "PROGRAMFILES", "\\ffmpeg\\bin");
            // Chocolatey 安装路径
            paths.add("C:\\ProgramData\\chocolatey\\bin");
            // Scoop 安装路径
            String scoop = System.getenv("SCOOP");
            if (scoop != null) {
                paths.add(scoop + "\\shims");
                paths.add(scoop + "\\apps\\ffmpeg\\current\\bin");
            }
        } else if (IS_LINUX) {
            // Linux 常见路径
            paths.add("/usr/bin");
            paths.add("/usr/local/bin");
            paths.add("/opt/ffmpeg/bin");
            paths.add("/snap/bin");
            // Homebrew on Linux
            paths.add("/home/linuxbrew/.linuxbrew/bin");
        } else if (IS_MAC) {
            // macOS 常见路径
            paths.add("/usr/local/bin");
            paths.add("/opt/homebrew/bin");
            paths.add("/opt/homebrew/opt/ffmpeg/bin");
            paths.add("/usr/local/opt/ffmpeg/bin");
            // MacPorts
            paths.add("/opt/local/bin");
        }

        return paths;
    }

    private static void addEnvPath(List<String> paths, String envVar, String suffix) {
        String envValue = System.getenv(envVar);
        if (envValue != null) {
            paths.add(envValue + suffix);
        }
    }

    /**
     * 尝试使用 JavaCPP 绑定的 FFmpeg
     */
    private static Optional<String> findFromJavacpp() {
        try {
            // 尝试加载 JavaCPP FFmpeg 类
            Class.forName("org.bytedeco.ffmpeg.ffmpeg");
            log.info("检测到 JavaCPP FFmpeg 绑定可用");
            return Optional.of("javacpp:ffmpeg");
        } catch (ClassNotFoundException e) {
            log.debug("JavaCPP FFmpeg 绑定不可用");
            return Optional.empty();
        }
    }

    /**
     * 验证可执行文件是否可用
     */
    private static Optional<String> validateExecutable(String path, String executable) {
        if (!StringUtils.hasText(path)) {
            return Optional.empty();
        }

        try {
            File file = new File(path);
            if (!file.exists()) {
                return Optional.empty();
            }

            // 检查可执行权限（非 Windows）
            if (!IS_WINDOWS && !Files.isExecutable(file.toPath())) {
                return Optional.empty();
            }

            // 执行版本检查
            ProcessBuilder pb = new ProcessBuilder(path, "-version");
            pb.redirectErrorStream(true);
            Process process = pb.start();

            boolean completed = process.waitFor(5, TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
                return Optional.empty();
            }

            if (process.exitValue() == 0) {
                return Optional.of(file.getAbsolutePath());
            }
        } catch (Exception e) {
            log.debug("验证 {} 路径 {} 失败: {}", executable, path, e.getMessage());
        }

        return Optional.empty();
    }

    /**
     * 获取 FFmpeg 版本信息
     */
    public static String getFfmpegVersion(String ffmpegPath) {
        if (cachedVersion != null) {
            return cachedVersion;
        }

        if (!StringUtils.hasText(ffmpegPath) || isJavacppBinding(ffmpegPath)) {
            cachedVersion = "JavaCPP binding";
            return cachedVersion;
        }

        try {
            ProcessBuilder pb = new ProcessBuilder(ffmpegPath, "-version");
            pb.redirectErrorStream(true);
            Process process = pb.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                if (line != null) {
                    cachedVersion = line.trim();
                    return cachedVersion;
                }
            }
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.debug("获取 FFmpeg 版本失败: {}", e.getMessage());
        }

        cachedVersion = "Unknown";
        return cachedVersion;
    }

    /**
     * 检查是否使用 JavaCPP 绑定
     */
    public static boolean isJavacppBinding(String path) {
        return path != null && path.startsWith("javacpp:");
    }

    /**
     * 获取操作系统信息
     */
    public static String getOsInfo() {
        return String.format("%s (%s)", OS_NAME, System.getProperty("os.arch", "unknown"));
    }

    /**
     * 清除缓存（用于测试）
     */
    public static void clearCache() {
        cachedFfmpegPath = null;
        cachedFfprobePath = null;
        cachedVersion = null;
    }
}
