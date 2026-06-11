package org.td.message.webclient.sse.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.map.MapUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.TypeReference;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.td.common.core.utils.DateUtils;
import org.td.common.core.utils.StringUtils;
import org.td.message.common.enums.FunctionType;
import org.td.message.ffmpeg.service.VideoFrameService;
import org.td.message.util.JsonUtils;
import org.td.message.webclient.domain.FaceResult;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.domain.VideoFrame;
import org.td.message.webclient.service.SseWebClientService;
import org.td.message.webclient.sse.service.MessageProcessingService;
import org.td.message.webclient.sse.service.SseClientService;
import org.td.message.websocket.handler.WebSocketServer;

import java.io.IOException;
import java.util.*;

import static com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler.getObjectMapper;


/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse客户端服务类
 * @since : 2025-08-28
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SseClientServiceImpl implements SseClientService {

    private final SseWebClientService sseWebClientService;
    @Lazy
    @Autowired
    private VideoFrameService videoFrameService;

    private final WebSocketServer webSocketServer;

    private final MessageProcessingService messageProcessingService;
//
//    @Lazy
//    @Autowired
//    private SseStreamWatchdogService sseStreamWatchdogService;

    /**
     * 连接到SSE服务
     * @param sseConnection SSE连接信息
     * @return 连接是否成功
     */
    public boolean connectToService(SseConnection sseConnection) {
        String url="/api/v1/results/stream";//地址写死
        String clientId = sseConnection.getClientId();
        String cameraUrl = sseConnection.getCameraUrl();
        //开启ffmpeg任务
        String result = videoFrameService.startFrameExtraction(cameraUrl, clientId,
            sseConnection.getTaskType(), sseConnection.getTaskChildrenType(),
            sseConnection.getStreamId());
        if(StringUtils.isEmpty(result)){
            log.error("开启ffmpeg上传视频帧时间失败");
            return false;
        }
        try {
            sseWebClientService.connect(
                sseConnection,
                this::handleMessage,
                this::handleError
            );
            log.info("连接到 SSE 服务：{}，clientId：{},同时开始获取视频帧进行传输", url, clientId);
        } catch (Exception e) {
            log.error("无法连接到 SSE 服务：{},或开启ffmpeg上传视频帧时间失败", url, e);
            videoFrameService.stopFrameExtraction(clientId);
            return false;
        }

        return true;
    }

    /**
     * 专用于重连的 SSE 连接方法
     * <p>不启动新的 ffmpeg 进程，仅重新建立 SSE 连接</p>
     * @param sseConnection SSE连接信息
     * @param existingSessionId 已存在的会话ID
     * @return 连接是否成功
     */
    @Override
    public boolean connectToServiceForReconnect(SseConnection sseConnection, String existingSessionId) {
        String url = "/api/v1/results/stream";
        String clientId = existingSessionId;  // 使用已存在的会话ID
        try {
            sseWebClientService.connect(
                sseConnection,
                this::handleMessage,
                this::handleError
            );
            log.info("重连 SSE 服务成功：{}，clientId：{}", url, clientId);
            return true;
        } catch (Exception e) {
            log.error("重连 SSE 服务失败：{}", url, e);
            return false;
        }
    }

    @Override
    public void sendVideoFrames(VideoFrame videoFrame) {
        sseWebClientService.sendVideoFrames(videoFrame);
    }

    @Override
    public void disconnectByClientId(String clientId) {
        //断开sse
        sseWebClientService.disconnect(clientId);
        //断开ffmpeg
        videoFrameService.stopFrameExtraction(clientId);
        //取消监控
        unregisterWatchdog(clientId);
    }

    @Override
    public void unregisterWatchdog(String clientId) {
//        if (sseStreamWatchdogService != null) {
//            sseStreamWatchdogService.unregister(clientId);
//        }
    }



    @Override
    public void cleanVideoSource(String sourceId) {
        sseWebClientService.cleanVideoSource(sourceId);
    }

    @Override
    public SseConnection getActiveConnectionByClientId(String sessionId) {
        return sseWebClientService.getActiveConnectionByClientId(sessionId);
    }

    @Override
    public void sendDetectionVideoFrames(VideoFrame videoFrame) {
        sseWebClientService.sendDetectionVideoFrames(videoFrame);
    }

    @Override
    public void disconnectSse(String sessionId) {
        //断开sse
        sseWebClientService.disconnect(sessionId);
    }

    /**
     * 发送消息到SSE服务
     * @param url 服务URL
     * @param clientId 客户端ID
     * @param message 消息内容
     */
    public void sendMessageToService(String url, String clientId, String message) {
        try {
            sseWebClientService.sendMessage(url, clientId, message);
            log.info("发送到服务 {} 的消息：{}", url, message);
        } catch (Exception e) {
            log.error("无法向服务发送消息：{}", url, e);
        }
    }

    /**
     * 处理接收到的消息
     * @param message 消息内容
     */
    private void handleMessage(Map<String, Object> message) {
        try {
            if(MapUtil.isNotEmpty(message)){
                JSONObject from = JSONObject.from(message);
                System.out.println(from);
                SseConnection connection = from.getObject("sseConnection",
                    SseConnection.class);
                if(connection==null){
                    log.error("接收到的消息中未找到sseConnection");
                    return;
                }
                Integer taskType = connection.getTaskType();
                FunctionType type = FunctionType.getType(taskType);
                switch (type){
                    case FACE_RECOGNITION:
                        String sourceId = message.get("source_id").toString();
                        long frameId = Long.parseLong(message.getOrDefault("frame_id", 0).toString());
                        String frame = videoFrameService.getSession(sourceId, frameId);//获取帧
                        // 检查消息类型并正确处理
                        Object facesObj = message.get("faces");
                        List<Map<String, Object>> faces = null;
                        if (facesObj instanceof List) {
                            faces = (List<Map<String, Object>>) facesObj;
                        } else {
                            faces = Collections.emptyList();
                        }
                        if(CollUtil.isNotEmpty(faces)){//有人脸进行消息处理
                            //System.out.println(faces);
                            //去掉不是活体的人员
                            faces = faces.stream().filter(face -> {
                                Object isLive = face.get("is_live");
                                return Boolean.TRUE.equals(isLive);
                            }).toList();
                            //获取sse连接信息
                            SseConnection sseConnection=sseWebClientService.getActiveConnectionByClientId(sourceId);
                            //给ws客户端发送检测结果，如果有存在订阅的话
                            message.put("createTime", DateUtils
                                .parseDateToStr(DateUtils.YYYY_MM_DD_HH_MM_SS, DateUtils.getNowDate()));
                            from.put("faces",faces);
                            webSocketServer.send(sourceId,from.toString());
                            if(CollUtil.isNotEmpty(faces)){
                                //消息处理
                                messageProcessingService.processMessage(faces,frame,sseConnection);
                            }
                        }
                        break;
                    case FACE_DETECTION:
//                        String clientId = connection.getClientId();//先不处理逻辑
//                        webSocketServer.send(clientId,from.toString());
                        break;
                    default:
                        break;
                }

            }
        } catch (Exception e) {
            log.error("无法处理消息： " + message, e);
            //throw new RuntimeException("Message handling failed", e);
        }
        log.info("收到来自 SSE 服务的消息：{}", message);
    }

    public static void main(String[] args) throws IOException {
        String a="60.0";
        long l = Long.parseLong(a);
        System.out.println(l);
    }
    private static void parseByEntity(String standardJson) throws IOException {
        FaceResult faceResult = getObjectMapper().readValue(standardJson, FaceResult.class);
        System.out.println(faceResult);
        // 直接通过实体类getter获取字段，编译期类型校验，无空指针风险
//        Face firstFace = result.getFaces().get(0);
//        Debug debug = firstFace.getDebug();
//        Perf perf = result.getPerf();

//        System.out.println("\n=== 实体类解析结果 ===");
//        System.out.println("源ID：" + result.getSourceId());
//        System.out.println("识别姓名：" + firstFace.getName());
//        System.out.println("活体分数：" + firstFace.getLivenessScore());
//        System.out.println("TOP1人员ID：" + debug.getTop1PersonId());
//        System.out.println("检测耗时(ms)：" + perf.getDetMs());
    }


//    public static void main(String[] args) {
//        String input = "{source_id=11032_0, mode=recognition, frame_id=7, t_capture_ms=1756876717703000, img_w=2560, img_h=1440, faces=[], perf={det_ms=3.8573741912841797, trk_ms=0.34618377685546875, enc_ms=55.79042434692383, total_ms=59.99398231506348}, frame_width=2560, frame_height=1440}";
//        String json = convertToJson(input);
//        JSONObject jsonObject = JSONObject.parseObject(json);
//        List<JSONObject> faces = jsonObject.getList("faces", JSONObject.class);
//        if(CollUtil.isNotEmpty(faces)){
//            System.out.println(faces);
//        }else
//        System.out.println(faces);
//    }

    /**
     * 处理错误
     * @param error 错误信息
     */
    private void handleError(Throwable error) {
        log.error("SSE 连接错误: {}", error.getMessage());
        // 错误将被 Reactor Retry 机制自动处理（最多重试5次，间隔10秒）
        // 重试耗尽后，ProcessMonitorService 定时任务会检测异常并触发重连
    }

    /**
     * 断开所有连接
     */
    public void disconnectAll() {
        sseWebClientService.getActiveConnections().keySet().forEach(clientId -> {
            sseWebClientService.disconnect(clientId);
            log.info("Disconnected client: {}", clientId);
        });
    }


}
