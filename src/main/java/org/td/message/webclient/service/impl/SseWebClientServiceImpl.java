package org.td.message.webclient.service.impl;

import cn.hutool.core.map.MapUtil;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.td.common.core.utils.StringUtils;
import org.td.message.common.enums.FunctionType;
import org.td.message.common.enums.SseEvevtStatus;
import org.td.message.ffmpeg.service.VideoFrameService;
import org.td.message.util.JsonUtils;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.domain.VideoFrame;
import org.td.message.webclient.service.SseWebClientService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static cn.hutool.core.thread.ThreadUtil.sleep;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse客户端服务类
 * @since : 2025-08-28
 */
@Slf4j
@Service("sseClientService")
public class SseWebClientServiceImpl implements SseWebClientService {

    private final WebClient webClientFace;
    private final WebClient webClientGoal;
    private final ObjectMapper objectMapper;
    //private final VideoFrameService videoFrameService;
    @Lazy
    @Autowired
    private VideoFrameService videoFrameService;
    private final Map<String, SseConnection> activeConnections = new ConcurrentHashMap<>();
    private static final int MAX_RETRY_ATTEMPTS = 5;
    private static final Duration RETRY_DELAY = Duration.ofSeconds(10);



    public SseWebClientServiceImpl(@Qualifier("webClientFace") WebClient webClientFace,
                                   @Qualifier("webClientGoal") WebClient webClientGoal,
                                   ObjectMapper objectMapper) {
        this.webClientFace = webClientFace;
        this.webClientGoal = webClientGoal;
        this.objectMapper = objectMapper;
    }

    /**
     * 连接到SSE服务
     * @param sseConnection SSE连接信息
     * @param messageHandler 消息处理器
     * @param errorHandler 错误处理器
     * @return 连接ID
     */
    @Override
    public String connect(SseConnection sseConnection,
                          Consumer<Map<String, Object>> messageHandler,
                          Consumer<Throwable> errorHandler) {
        log.info("正在连接到SSE服务...");
        String clientId = sseConnection.getClientId();
        FunctionType type = FunctionType.getType(sseConnection.getTaskType());

        Flux<ServerSentEvent> eventStream = null;
        if(type.equals(FunctionType.FACE_RECOGNITION)){
            String url = "/api/v1/results/stream";
            sseConnection.setUrl(url);
            String connectUrl =url +"?source_id="+clientId+"&mode="+type.getValue();
            eventStream = webClientFace.get()
                .uri(connectUrl)
                .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
                .retrieve()
                .bodyToFlux(ServerSentEvent.class);
        }
        if(type.equals(FunctionType.FACE_DETECTION)){
            ///api/v1/streams/1/events
            eventStream = webClientFace.get()
                .uri(sseConnection.getUrl())
                .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
                .retrieve()
                .bodyToFlux(ServerSentEvent.class);
        }
//        // 创建消息流
//        Flux<ServerSentEvent> eventStream = webClientFace.get()
//            .uri(connectUrl)
//            .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
//            .retrieve()
//            .bodyToFlux(ServerSentEvent.class);

        // 创建连接对象
//        SseConnection connection = new SseConnection();
//        connection.setClientId(clientId);
//        connection.setUrl(url);

        // 订阅事件流
        sseConnection.setSubscription(
            eventStream
                .timeout(Duration.ofMinutes(30)) // 30分钟超时
                .retryWhen(
                    Retry.fixedDelay(MAX_RETRY_ATTEMPTS, RETRY_DELAY)
                        .filter(throwable -> {
                            // 只对特定异常进行重试
                            log.error("SSE连接异常:{}, 尝试重连...",throwable.getMessage());
                            return true;
                        })
                        .onRetryExhaustedThrow((retryBackoffSpec, retrySignal) -> {
                            log.error("重连次数已用尽，最终连接失败");
                            return retrySignal.failure();
                        })
                )
                .subscribe(
                    event -> {
                        String evented = event.event();
                        if(StringUtils.isNotEmpty(evented)&&null!=event.data()){
                            log.info("接收到SSE消息: {}", event.data());
                            String json = JsonUtils.convertToJson(event.data().toString());
                            JSONObject mesgData = JSONObject.parseObject(json);
                            SseEvevtStatus value = SseEvevtStatus.getValue(evented);
                            switch (value) {
                                case CONNECCTED:
                                    System.out.printf("✓ 已连接到源: %s, 模式: %s%n",
                                        mesgData.get("source_id"),
                                        mesgData.get("mode"));
                                    // 更新最后消息时间
                                    sseConnection.updateLastMessageTime();
                                    break;
                                case RESULT:
                                    try {
                                        // 更新最后消息时间
                                        sseConnection.updateLastMessageTime();
                                        Map<String, Object> data = (Map<String, Object>) event.data();
                                        if(MapUtil.isEmpty( data)){
                                            data=new HashMap<>();
                                        }
                                        data.put("sseConnection", sseConnection);
                                        messageHandler.accept(data);
                                    } catch (Exception e) {
                                        throw new RuntimeException(e);
                                    }
                                    break;
                                case PING:
                                    // 更新最后消息时间
                                    sseConnection.updateLastMessageTime();
                                    //重新启动帧截服务
                                    System.out.println("收到保活信号");
//                                    boolean b = videoFrameService.reconnectSession(clientId);
//                                    if (!b) {
//                                        System.out.println("重新启动帧截服务失败");
//                                    }else System.out.println("重新启动帧截服务成功");
                                    break;
                                case ERROR:
                                    System.err.printf("错误: %s%n", mesgData.get("error"));
                                    break;
                                case EED:
                                    System.out.printf("流结束: %s%n", mesgData.get("reason"));
                                    break;
                            }
                        }
                    },
                    errorHandler::accept,
                    () -> {
                        // 完成回调
                        activeConnections.remove(clientId);
                    }
                )
        );
        activeConnections.put(clientId, sseConnection);
        return clientId;
    }

    /**
     * 发送消息到SSE服务
     * @param url SSE服务URL
     * @param clientId 客户端ID
     * @param message 消息内容
     */
    @Override
    public void sendMessage(String url, String clientId, String message) {
        try {
            Map<String, String> request = Map.of(
                "clientId", clientId,
                "message", message
            );
            webClientFace.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(objectMapper.writeValueAsString(request))
                .retrieve()
                .bodyToMono(Void.class)
                .block(); // 同步等待响应
        } catch (Exception e) {
            throw new RuntimeException("发送消息失败", e);
        }
    }

    /**
     * 断开SSE连接
     * @param clientId 客户端ID
     */
    @Override
    public void disconnect(String clientId) {
        SseConnection connection = activeConnections.get(clientId);
        if (connection != null && connection.getSubscription() != null) {
            connection.getSubscription().dispose();
            activeConnections.remove(clientId);
            // 通知服务端断开连接
            try {
                webClientFace.delete()
                    .uri("/api/v1/results/source/{clientId}", clientId)
                    .retrieve()
                    .bodyToMono(Void.class)
                    .subscribe();
            } catch (Exception e) {
                // 忽略断开连接的错误
            }
        }
    }

    /**
     * 获取所有活跃连接
     * @return 活跃连接Map
     */
    @Override
    public Map<String, SseConnection> getActiveConnections() {
        return new ConcurrentHashMap<>(activeConnections);
    }

    @Override
    public void sendVideoFrames(VideoFrame videoFrame) {
        try {
            MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
            bodyBuilder.part("source_id", videoFrame.getSourceId());
            bodyBuilder.part("frame_id", videoFrame.getFrameId());
            bodyBuilder.part("timestamp", videoFrame.getTimestamp());
            bodyBuilder.part("image", videoFrame.getFrameData(), MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Disposition", "form-data; name=image; filename=frame.jpg");
            bodyBuilder.part("use_liveness", videoFrame.getUseLiveness());
            bodyBuilder.part("use_person_detection", videoFrame.getUse_person_detection());
            bodyBuilder.part("mode", videoFrame.getMode());

            // 异步非阻塞上传，避免同步等待导致延迟累积
            webClientFace.post()
                .uri(videoFrame.getUrl())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
                .retrieve()
                .bodyToMono(String.class)
                .subscribe(
                    result -> log.debug("发送视频帧成功: sourceId={}, frameId={}", videoFrame.getSourceId(), videoFrame.getFrameId()),
                    error -> log.warn("发送视频帧失败: sourceId={}, frameId={}, error={}", videoFrame.getSourceId(), videoFrame.getFrameId(), error.getMessage())
                );
        } catch (Exception e) {
            log.warn("构建/发送视频帧数据失败: sourceId={}, frameId={}, error={}", videoFrame.getSourceId(), videoFrame.getFrameId(), e.getMessage());
        }
    }

    /**
     * 图片缩放方法（指定目标宽高）
     * @param sourceImageFile 源图片文件
     * @param targetImageFile 目标图片文件（缩放后保存路径）
     * @param targetWidth 目标宽度
     * @param targetHeight 目标高度
     * @param formatName 图片格式（如jpg、png、bmp）
     * @throws IOException 图片读取/写入异常
     */
    public static void resizeImage(File sourceImageFile, File targetImageFile,
                                   int targetWidth, int targetHeight, String formatName) throws IOException {
        // 1. 读取源图片帧
        BufferedImage sourceImage = ImageIO.read(sourceImageFile);
        if (sourceImage == null) {
            throw new IOException("无法读取源图片，文件可能损坏或格式不支持");
        }

        // 2. 创建目标尺寸的BufferedImage（保持图片色彩模式与源图片一致）
        BufferedImage targetImage = new BufferedImage(
            targetWidth,
            targetHeight,
            sourceImage.getType() == 0 ? BufferedImage.TYPE_INT_ARGB : sourceImage.getType()
        );

        // 3. 获取绘图对象，执行缩放绘制（基础缩放算法）
        Graphics2D g2d = targetImage.createGraphics();
        // 可选：开启抗锯齿，提升缩放后图片的平滑度
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        // 绘制缩放后的图片（从(0,0)位置开始，填充整个目标BufferedImage）
        g2d.drawImage(sourceImage, 0, 0, targetWidth, targetHeight, null);
        // 释放绘图资源
        g2d.dispose();

        // 4. 保存缩放后的图片到目标文件
        ImageIO.write(targetImage, formatName, targetImageFile);
    }

    @Override
    public void cleanVideoSource(String sourceId) {
        // 清除视频源
        String url="/api/v1/ingest/source/"+sourceId;
        try {
            webClientFace.delete()
                .uri(url)
                .retrieve()
                .bodyToMono(Void.class)
                .subscribe();
        } catch (Exception e) {
            // 忽略断开连接的错误
        }
        sleep(1000);
    }

    @Override
    public SseConnection getActiveConnectionByClientId(String sourceId) {
        return activeConnections.getOrDefault(sourceId, null);
    }

    @Override
    public void sendDetectionVideoFrames(VideoFrame videoFrame) {
        try {
            MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
            bodyBuilder.part("stream_id ", videoFrame.getSourceId());
            bodyBuilder.part("frame_id", videoFrame.getFrameId());
            bodyBuilder.part("frame", videoFrame.getFrameData(), MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Disposition", "form-data; name=image; filename=frame.jpg");

            // 异步非阻塞上传
            webClientGoal.post()
                .uri(videoFrame.getUrl())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
                .retrieve()
                .bodyToMono(String.class)
                .subscribe(
                    result -> log.debug("发送检测帧成功: sourceId={}, frameId={}", videoFrame.getSourceId(), videoFrame.getFrameId()),
                    error -> log.warn("发送检测帧失败: sourceId={}, frameId={}, error={}", videoFrame.getSourceId(), videoFrame.getFrameId(), error.getMessage())
                );
        } catch (Exception e) {
            log.warn("构建/发送检测帧失败: sourceId={}, frameId={}, error={}", videoFrame.getSourceId(), videoFrame.getFrameId(), e.getMessage());
        }
    }

}

