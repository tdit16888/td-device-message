package org.td.message.websocket.manager;

import cn.hutool.core.collection.CollUtil;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.util.DateUtils;
import jakarta.annotation.PostConstruct;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.WebSocketContainer;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.websocket.WsWebSocketContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.td.message.common.enums.ChildrenFunctionType;
import org.td.message.common.enums.FunctionType;
import org.td.message.util.SpringUtils;
import org.td.message.webclient.service.WebClientService;
import org.td.message.websocket.entity.ConnectionInfo;
import org.td.message.websocket.entity.dto.ConnectionDto;
import org.td.message.common.enums.ConnectionStatus;
import org.td.message.websocket.handler.ClientWebSocketHandler;
import org.td.message.websocket.service.WebSocketService;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.baomidou.mybatisplus.core.toolkit.ObjectUtils.isNotEmpty;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : websocket连接处理
 * @since : 2025-06-25
 */
@Slf4j
public class WebSocketClientManager {
    // 存储所有WebSocket连接
    private final Map<String, ConnectionInfo> connections = new ConcurrentHashMap<>();
    private WebSocketClient client = new StandardWebSocketClient();
    private final ScheduledExecutorService reconnectExecutor = Executors.newScheduledThreadPool(4);
    // 增加缓冲区大小配置
    private final int maxTextMessageBufferSize = 4 * 1024 * 1024; // 4MB
    private final int maxBinaryMessageBufferSize = 4 * 1024 * 1024; // 4MB
    private final long asyncSendTimeout = 60 * 1000L; // 30秒

    private final WebClientService webClientService=SpringUtils.getBean("webClientService");

    private final WebSocketService webSocketService=SpringUtils.getBean("webSocketService");

    @PostConstruct
    public void init() {
        // 创建自定义 WebSocket 容器
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();

        // 设置缓冲区大小
        if (container instanceof WsWebSocketContainer) {
            WsWebSocketContainer wsContainer = (WsWebSocketContainer) container;
            wsContainer.setDefaultMaxTextMessageBufferSize(maxTextMessageBufferSize);
            wsContainer.setDefaultMaxBinaryMessageBufferSize(maxBinaryMessageBufferSize);
            wsContainer.setAsyncSendTimeout(asyncSendTimeout);
        }
        this.client = new StandardWebSocketClient(container);
        log.info("websocket初始化完成!");
    }

    /**
     * 连接到WebSocket服务器
     * @param connectionDto 参数实体
     */
    public void connect(ConnectionDto connectionDto) {
        String serverId = connectionDto.getServerId();
        String url = connectionDto.getUrl();
        String type = connectionDto.getType();
        Long cameraId = connectionDto.getCameraId();
        String subtypes = connectionDto.getSubtypes();
        log.info("正在连接到服务器: {}", serverId);
        List<ConnectionInfo> list = connections.values().stream()
            .filter(connectionInfo -> connectionInfo.getCameraId().equals(cameraId)
                && connectionInfo.getType().equals(type)&&subtypes.equals(connectionInfo.getSubtypes())).toList();
        if (CollUtil.isNotEmpty(list)){
            log.warn("连接 {} 已存在", serverId);
            connections.remove(serverId);//删除旧连接
        }
        // 创建连接信息对象
        ConnectionInfo connectionInfo = new ConnectionInfo(serverId, url);
        connectionInfo.setCameraId(connectionDto.getCameraId());
        connectionInfo.setType(type);
        connectionInfo.setSubtypes(connectionDto.getSubtypes());
        connections.put(serverId, connectionInfo);
        WebSocketHandler handler = new ClientWebSocketHandler(serverId, this);
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.set("Sec-WebSocket-Extensions", "permessage-deflate");
        client.doHandshake(handler, headers, URI.create(url))
            .addCallback(
                session -> {
                    connectionInfo.setSession(session);
                    connectionInfo.setStatus(ConnectionStatus.CONNECTED.getValue());
                    connectionInfo.setLastActivity(new Date());
                    log.info("已连接到服务器: {}", serverId);
                    //向服务端发送配置信息
//                    if(type != null){
//                        try {
//                            String cameraUrl = connectionDto.getCameraUrl();
//                            JSONObject config = new JSONObject();
//                            FunctionType value = FunctionType.getType(type);
//                            switch (value){
//                                case FACE_RECOGNITION://人脸识别的配置信息
//                                    config.put("camera_source", cameraUrl);
//                                    config.put("threshold",0.35);
//                                    config.put("device","cuda");
//                                    config.put("width",640);
//                                    config.put("height",640);
//                                    break;
//                                case OBJECT_DETECTION://目标检测的配置信息
//                                    config.put("type", "start_stream");
//                                    JSONObject data = new JSONObject();
//                                    data.put("source", cameraUrl);
//                                    data.put("fps", 30);
//                                    data.put("resolution", new int[]{640, 480});
//                                    config.put("data", data);
//                                    break;
//                                default:
//                                    log.error("不支持的函数类型: {}", type);
//                            }
//                            sendMessage(serverId, JSON.toJSONString(config));
//                            log.info("将配置信息发送到服务器: {}:,{}", serverId, config);
//                        } catch (IOException e) {
//                            throw new RuntimeException(e);
//                        }
//                    }
                },
                ex -> {
                    connectionInfo.setStatus(ConnectionStatus.FAILED.getValue());
                    connectionInfo.setError(ex.getMessage());
                    log.error("与 {} 的连接失败： {}", serverId, ex.getMessage());
                    connections.remove(serverId);//移除连接信息
                }
            );
    }

    /**
     * 带重试机制的连接
     * @param serverId 服务器标识
     * @param url WebSocket服务器地址
     * @param maxAttempts 最大重试次数
     * @param retryInterval 重试间隔(秒)
     */
    public void connectWithRetry(String serverId, String url, int maxAttempts, int retryInterval) {
        if (connections.containsKey(serverId)) {
            log.warn("连接 {} 已存在", serverId);
            return;
        }

        ConnectionInfo connectionInfo = new ConnectionInfo(serverId, url);
        connectionInfo.setStatus(ConnectionStatus.CONNECTING.getValue());
        connections.put(serverId, connectionInfo);

        AtomicInteger attempts = new AtomicInteger(0);
        AtomicReference<Runnable> connectTaskRef = new AtomicReference<>();

        Runnable connectTask = () -> {
            // 如果已断开，不再尝试连接
            if (Objects.equals(connectionInfo.getStatus(), ConnectionStatus.DISCONNECTED.getValue())) {
                log.info("已手动断开与 {} 的连接。跳过重新连接。", serverId);
                return;
            }

            int currentAttempt = attempts.incrementAndGet();
            log.info("连接到 {} - 尝试 {}/{}", serverId, currentAttempt, maxAttempts);

            try {
                WebSocketHandler handler = new ClientWebSocketHandler(serverId, this);
                client.doHandshake(handler, new WebSocketHttpHeaders(), URI.create(url))
                    .addCallback(
                        session -> {
                            connectionInfo.setSession(session);
                            connectionInfo.setStatus(ConnectionStatus.CONNECTED.getValue());
                            connectionInfo.setLastActivity(new Date());
                            log.info("已成功连接到 {}", serverId);
                        },
                        ex -> {
                            handleConnectionFailure(serverId, url, maxAttempts, retryInterval, currentAttempt, connectionInfo, connectTaskRef.get());
                        }
                    );
            } catch (Exception e) {
                log.error("{} 的连接尝试期间出现意外错误：{}", serverId, e.getMessage(), e);
                handleConnectionFailure(serverId, url, maxAttempts, retryInterval, currentAttempt, connectionInfo, connectTaskRef.get());
            }
        };

        connectTaskRef.set(connectTask);
        connectTask.run();
    }

    private void handleConnectionFailure(String serverId, String url, int maxAttempts, int retryInterval,
                                         int currentAttempt, ConnectionInfo connectionInfo, Runnable connectTask) {
        if (currentAttempt < maxAttempts) {
            log.warn("与 {} 的连接失败（尝试 {}）。在 {} 秒内重试...", serverId, currentAttempt, retryInterval);
            reconnectExecutor.schedule(connectTask, retryInterval, TimeUnit.SECONDS);
        } else {
            connectionInfo.setStatus(ConnectionStatus.FAILED.getValue());
            connectionInfo.setError("在 " + maxAttempts + " 尝试后失败");
            log.error("尝试 {} 次后无法连接到 {}", serverId, maxAttempts);
        }
    }
//    public void connectWithRetry(String serverId, String url, int maxAttempts, int retryInterval) {
//        ConnectionInfo connectionInfo = new ConnectionInfo(serverId, url);
//        connectionInfo.setStatus("CONNECTING");
//        connections.put(serverId, connectionInfo);
//
//        AtomicInteger attempts = new AtomicInteger(0);
//        var ref = new Object() {
//            Runnable connectTask = null;
//        };
//
//        ref.connectTask = () -> {
//            try {
//                if (connections.get(serverId).getStatus().equals("DISCONNECTED")) {
//                    return; // 如果已经主动断开，不再重连
//                }
//
//                int currentAttempt = attempts.incrementAndGet();
//                log.info("Attempting to connect to {} (attempt {}/{})", serverId, currentAttempt, maxAttempts);
//
//                WebSocketHandler handler = new ClientWebSocketHandler(serverId, this);
//                client.doHandshake(handler, new WebSocketHttpHeaders(), URI.create(url))
//                    .addCallback(
//                        session -> {
//                            connectionInfo.setSession(session);
//                            connectionInfo.setStatus("CONNECTED");
//                            connectionInfo.setLastActivity(new Date());
//                            log.info("Connected to server: {}", serverId);
//                        },
//                        ex -> {
//                            if (currentAttempt < maxAttempts) {
//                                log.warn("Connection to {} failed (attempt {}), retrying in {} seconds",
//                                    serverId, currentAttempt, retryInterval);
//                                reconnectExecutor.schedule(
//                                    () -> ref.connectTask.run(),
//                                    retryInterval, TimeUnit.SECONDS
//                                );
//                            } else {
//                                connectionInfo.setStatus("FAILED");
//                                connectionInfo.setError("Failed after " + maxAttempts + " attempts");
//                                log.error("Failed to connect to {} after {} attempts", serverId, maxAttempts);
//                            }
//                        }
//                    );
//            } catch (Exception e) {
//                log.error("Error during connection attempt: {}", e.getMessage());
//            }
//        };
//
//        ref.connectTask.run();
//    }

    /**
     * 发送消息到指定服务器
     * @param serverId 目标服务器标识
     * @param message 消息内容
     */
    public void sendMessage(String serverId, String message) throws IOException {
        // 检查消息大小
        if (message.getBytes(StandardCharsets.UTF_8).length > maxTextMessageBufferSize) {
            throw new IOException("消息超出允许的最大大小 （"+
                maxTextMessageBufferSize + "字节)");
        }
        ConnectionInfo connectionInfo = connections.get(serverId);
        if (connectionInfo != null && connectionInfo.isConnected()) {
            connectionInfo.getSession().sendMessage(new TextMessage(message));
            connectionInfo.setLastActivity(new Date());
        } else {
            throw new IOException("连接不可用： " + serverId);
        }
    }

    /**
     * 广播消息到所有连接
     * @param message 消息内容
     */
    public void broadcast(String message) {
        connections.forEach((id, info) -> {
            if (info.isConnected()) {
                try {
                    info.getSession().sendMessage(new TextMessage(message));
                    info.setLastActivity(new Date());
                } catch (IOException e) {
                    log.error("向 {} 广播时出错", id, e);
                }
            }
        });
    }

    /**
     * 关闭指定连接
     * @param serverId 服务器标识
     */
    public void disconnect(String serverId) throws IOException {
        ConnectionInfo connectionInfo = connections.get(serverId);
        if (connectionInfo != null && connectionInfo.isConnected()) {
            connectionInfo.getSession().close();
            connectionInfo.setStatus("DISCONNECTED");
            connections.remove(serverId);
            log.info("已与服务器断开连接： {}", serverId);
        }
    }

    /**
     * 关闭所有连接
     */
    public void disconnectAll() {
        connections.forEach((id, info) -> {
            if (info.isConnected()) {
                try {
                    info.getSession().close();
                    info.setStatus("DISCONNECTED");
                    log.info("已与服务器断开连接： {}", id);
                } catch (IOException e) {
                    log.error("从 {} 断开连接时出错", id, e);
                }
            }
        });
    }

    /**
     * 处理接收到的消息
     * @param serverId 来源服务器标识
     * @param message 消息内容
     */
    public void handleMessage(String serverId, String message) throws IOException {
        ConnectionInfo connectionInfo = connections.get(serverId);
        //请求处理
        if (isNotEmpty(connectionInfo )) {
            connectionInfo.setLastActivity(new Date());
            //处理消息
            webSocketService.handleUnifiedMessage(connectionInfo, message, null);
            //connectionInfo.addMessage("RECEIVED", message);
            //log.info("[{}] 收到消息： {}", serverId, message);
//            //处理消息
////            JSONObject jsonObject = JSONObject.parseObject(message);
//            FunctionType type = FunctionType.getType(Integer.parseInt(connectionInfo.getType()));
//            switch (type) {
//                case FACE_RECOGNITION://识别人员处理
//                    log.info("识别人员处理");
//                    ChildrenFunctionType chidrenType = ChildrenFunctionType.
//                        getChidrenType(Integer.valueOf(connectionInfo.getSubtypes()));
//                    switch (chidrenType) {
//                        case ATTENDANCE_STATISTICS://考勤统计
//                            webClientService.getFunctionList(message);//处理接收到消息
//                            break;
//                        case STATISTICS_ON_PERSONNEL_ACTIVITIES://人员活动统计
//                            webClientService.postData(JSONObject.parseObject(message), connectionInfo);
//                            break;
//                        case VISITOR_STATISTICS://访客统计
//
//                            break;
//                        default:
//                            break;
//                }
//                    break;
//                case FACE_DETECTION:
//                    break;
//                case FACE_VERIFY:
//                    break;
//                default:
//                    log.info("未处理的消息类型： {}", type);
//                    break;
//            }
        }
    }

    public void handleBinaryMessage(String serverId, byte[] binaryData) throws IOException {
        ConnectionInfo connectionInfo = connections.get(serverId);
        if (connectionInfo != null) {//处理二进制消息
            connectionInfo.setLastActivity(new Date());
            webSocketService.handleUnifiedMessage(connectionInfo, null, binaryData);
        }
    }

//    private void processBinaryMessage(String serverId, byte[] binaryData) {
//        // 1. 尝试解析为文本（如果是文本数据）
//        try {
//            String textMessage = new String(binaryData, StandardCharsets.UTF_8);
//            //log.info("[{}] 收到文本形式的二进制文件：{}", serverId, textMessage);
//            //handleMessage(serverId, textMessage);
//            return;
//        } catch (Exception e) {
//            // 不是文本数据，继续处理
//        }
//        //判断是否是有访客任务
//        ConnectionInfo connectionInfo = connections.get(serverId);
//        if(isNotEmpty(connectionInfo)){
//
//        }
//        // 2. 处理二进制数据
//        log.info("[{}] 收到二进制消息：{} 字节", serverId, binaryData.length);
//        // 暂时不保存，仅记录日志
//        log.info("[{}] 暂不处理二进制消息", serverId);
//        /*try {
//            Path tempFile = Files.createTempFile("ws-binary-", ".bin");
//            Files.write(tempFile, binaryData);
//            log.info("[{}] 已将二进制消息保存到： {}", serverId, tempFile);
//        } catch (IOException e) {
//            log.error("[{}] 无法保存二进制消息： {}", serverId, e.getMessage());
//        }*/
//    }

    // 添加二进制消息发送方法
    public void sendBinaryMessage(String serverId, byte[] binaryData) throws IOException {
        ConnectionInfo connectionInfo = connections.get(serverId);
        if (connectionInfo != null && connectionInfo.isConnected()) {
            connectionInfo.getSession().sendMessage(new BinaryMessage(binaryData));
            connectionInfo.setLastActivity(new Date());
            connectionInfo.addBinaryMessage("SENT", binaryData);
        } else {
            throw new IOException("连接不可用：" + serverId);
        }
    }

    /**
     * 获取所有连接信息
     * @return 连接信息列表
     */
    public List<ConnectionInfo> getAllConnections() {
        return List.of((ConnectionInfo) connections.values());
    }

    /**
     * 获取所有连接信息
     * @return 连接信息列表
     */
    public List<JSONObject> getConnections() {
        //指定返回字段
        List<JSONObject> list = connections.values().stream().map(info -> {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("serverId", info.getServerId());
            jsonObject.put("url", info.getUrl());
            jsonObject.put("status", info.getStatus());
            return jsonObject;
        }).toList();
        return list;
    }

    /**
     * 获取指定连接信息
     * @param serverId 服务器标识
     * @return 连接信息
     */
    public ConnectionInfo getConnectionInfo(String serverId) {
        return connections.get(serverId);
    }

    // 心跳检测，每30秒发送一次ping
    @Scheduled(fixedRate = 30000)
    public void heartbeatCheck() {
        connections.forEach((id, info) -> {
            if (info.isConnected()) {
                try {
                    info.getSession().sendMessage(new TextMessage("{\"type\":\"ping\"}"));
                    info.setLastActivity(new Date());
                } catch (IOException e) {
                    log.warn("{} 的检测信号失败： {}", id, e.getMessage());
                    info.setStatus("DISCONNECTED");
                }
            }
        });
    }

    public String getServerId() {
        return "server_"+ DateUtils.format(new Date(), "yyyyMMddHHmmss")+
            "_"+(getConnections().size()+1);
    }

    public List<JSONObject> getFunctionList(Long cameraId) {
        return connections.values().stream()
            .filter(info -> info.getCameraId().equals(cameraId))
            .map(info -> {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("serverId", info.getServerId());
            jsonObject.put("url", info.getUrl());
            jsonObject.put("type", info.getType());
            jsonObject.put("status", info.getStatus());
            return jsonObject;
        }).toList();
    }
}
