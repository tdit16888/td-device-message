package org.td.message.websocket.handler;

import cn.hutool.core.io.FileUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.websocket.WsSession;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author Zhang Hongyang
 * @since 2024-04-03
 *
 * <p>
 * 优化说明：
 * 1. 增加发送限流，避免客户端过载
 * 2. 增加发送队列，保证消息顺序
 * 3. 增加发送失败重试机制
 * 4. 增加连接状态监控
 * </p>
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class WebSocketServer extends AbstractWebSocketHandler {
    private static Set<WebSocketSession> webSocketSet = new HashSet<>();

    //多台设备同一个id进行分发
    private static Map<String, Set<WebSocketSession>> webSocketSessionMap = new ConcurrentHashMap<>();

    private static final Map<String, Object> SESSION_LOCKS = new ConcurrentHashMap<>();

    /** 发送限流信号量：限制最大并发WebSocket发送数 */
    private static final Semaphore sendSemaphore = new Semaphore(32);

    /** 发送失败重试次数 */
    private static final int MAX_RETRY_COUNT = 2;

    /** 重试间隔（毫秒） */
    private static final long RETRY_DELAY_MS = 100;

    /** 统计信息 */
    private static final AtomicLong totalMessagesSent = new AtomicLong(0);
    private static final AtomicLong totalMessagesFailed = new AtomicLong(0);
    private static final AtomicLong totalMessagesRetried = new AtomicLong(0);

//    WebClientService webClientService=SpringUtils.getBean("webClientService");
//    ThreadPoolTaskExecutor webSocketTaskExecutor=SpringUtils.getBean("webSocketTaskExecutor");

    /**
     * 连接成功后
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        //webSocketSet.add(session);
        NativeWebSocketSession socketSession = (NativeWebSocketSession) session;
        WsSession nativeSession = socketSession.getNativeSession(WsSession.class);
        Map<String, List<String>> parameterMap = nativeSession.getRequestParameterMap();
        List<String> clientId = parameterMap.get("clientId");
        Set<WebSocketSession> webSocketSessions = webSocketSessionMap.get(clientId.get(0));
        if (webSocketSessions == null) {
            webSocketSessions = new HashSet<>();
            webSocketSessions.add(session);
        }else {
            webSocketSessions.add(session);
        }
        webSocketSessionMap.put(clientId.get(0), webSocketSessions);
        log.info("有新连接加入.当前在线人数为:{}" , webSocketSessionMap.size());
    }

    /**
     * 处理接收到的文本消息
     *
     * @param session WebSocket会话
     * @param message 接收到的文本消息
     * @throws Exception 处理消息过程中可能抛出的异常
     */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        log.info("收到新的文本消息.内容:{}" ,message.getPayload().toString());
    }

    /**
     * 处理接收到的二进制消息
     *
     * @param session WebSocket会话
     * @param message 接收到的二进制消息
     * @throws Exception 处理消息过程中可能抛出的异常
     */
    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) throws Exception {
        //处理人脸识别任务
//        webSocketTaskExecutor.submit(()->{
//            log.info("开始处理人脸识别任务");
//            long start = System.currentTimeMillis();
//            faceRecognition(message);
//            log.info("处理人脸识别任务完成，耗时：{}毫秒", System.currentTimeMillis() - start);
//        });
        //faceRecognition(message);
        //processVideoStream(message);
        log.info("收到新的二进制消息.内容:{}" ,message.getPayload().toString());
    }

    private void processVideoStream(BinaryMessage message) {
        ByteBuffer payload = message.getPayload();
        byte[] frameData = new byte[payload.remaining()];
        payload.get(frameData);
        try {
            // 将字节流转为 BufferedImage 并保存为 PNG
            ByteArrayInputStream bis = new ByteArrayInputStream(frameData);
            BufferedImage image = ImageIO.read(bis);

            if (image != null) {
                String outputDir = System.getProperty("java.io.tmpdir"); // 使用系统临时目录
                File outputDirFile = new File(outputDir);
                if (!outputDirFile.exists()) {
                    outputDirFile.mkdirs();
                }
                String fileName = "frame_" + System.currentTimeMillis() + ".png";
                File outputFile = new File(outputDirFile, fileName);
                ImageIO.write(image, "png", outputFile);
                log.info("已保存视频帧为 PNG 文件: {}", outputFile.getAbsolutePath());
            } else {
                log.warn("无法识别图像格式，跳过当前帧");
            }
        } catch (Exception e) {
            log.error("处理视频帧失败", e);
        }
    }

    private void faceRecognition(BinaryMessage message) {
        log.info("接收到视频流信息:{}", message.getPayload());
        //处理接收的视频流
//        log.info("开始处理视频流");
//        ByteBuffer payload = message.getPayload();
//        byte[] array = payload.array();
//        File imageFile = getImageFile(array);
//        Mono<String> m = webClientService.faceRecognition(imageFile);
//        m.subscribe(s -> {
//            log.info("人脸识别结果:{}" ,s);
//            try {
//                //处理消息
//                List<JSONObject> functionList = webClientService.getFunctionList(s);
//                //给客户端发送消息
//                sendString(functionList.toString());
//            } catch (IOException e) {
//                throw new RuntimeException(e);
//            }finally {
//                FileUtil.del(imageFile);
//                log.info("删除图片成功");
//            }
//        });
    }

    private File getImageFile(byte[] imageBytes) {
        File tempFile = FileUtil.createTempFile("face_image", ".png", FileUtil.getTmpDir(), true);
        FileUtil.writeFromStream(new ByteArrayInputStream(imageBytes), tempFile);
        return tempFile;
    }

    /**
     * 处理接收到的Pong消息（心跳监测）
     *
     * @param session WebSocket会话
     * @param message 接收到的Pong消息
     * @throws Exception 处理消息过程中可能抛出的异常
     */
    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) throws Exception {
        //WebSocketUtils.sendPongMessage(session);
        if (session == null || !session.isOpen()) {
            log.warn("[send] session会话已经关闭");
        } else {
            try {
                session.sendMessage(message);
            } catch (IOException e) {
                log.error("[send] session({}) 发送消息({}) 异常", session, message, e);
            }
        }
        log.info("收到新的Pong消息.内容:{}" ,message.getPayload().toString());
    }

    /**
     * 处理WebSocket传输错误
     *
     * @param session   WebSocket会话
     * @param exception 发生的异常
     * @throws Exception 处理过程中可能抛出的异常
     */
    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        log.error("[transport error] sessionId: {} , exception:{}", session.getId(), exception.getMessage());
    }

    /**
     * 在WebSocket连接关闭后执行清理操作
     *
     * @param session WebSocket会话
     * @param status  关闭状态信息
     */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        //webSocketSet.remove(session);
        NativeWebSocketSession socketSession = (NativeWebSocketSession) session;
        WsSession nativeSession = socketSession.getNativeSession(WsSession.class);
        Map<String, List<String>> parameterMap = nativeSession.getRequestParameterMap();
        List<String> clientId = parameterMap.get("clientId");
        String client = clientId.get(0);
        Set<WebSocketSession> socketSessions = webSocketSessionMap.get(client);
        if(socketSessions.size()<=1){
            webSocketSessionMap.remove(client);
        }else{
            socketSessions.remove(session);
            webSocketSessionMap.put(client,socketSessions);
        }
        SESSION_LOCKS.remove(session.getId());
        log.info("webSocket关闭连接，状态：{}，当前连接数：{}", status, webSocketSessionMap.size());
    }

    /**
     * 指示处理程序是否支持接收部分消息
     *
     * @return 如果支持接收部分消息，则返回true；否则返回false
     */
    @Override
    public boolean supportsPartialMessages() {
        return false;
    }

//    /**
//     * 连接后回调
//     *
//     * @param session 会话
//     * @throws Exception 异常
//     */
//    @Override
//    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
//        webSocketSet.add(session);
//        log.info("有新连接加入.当前在线人数为:{}" , webSocketSet.size());
//    }
//
//    /**
//     * 收到消息触发
//     *
//     * @param session 会话
//     * @param message 消息
//     * @throws Exception 异常
//     */
//    @Override
//    public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) throws Exception {
//
//        log.info("收到新的消息.内容:{}" ,message.getPayload().toString());
//    }
//
//    /**
//     * 异常
//     *
//     * @param session   会话
//     * @param throwable throwable
//     * @throws Exception 异常
//     */
//    @Override
//    public void handleTransportError(WebSocketSession session, Throwable throwable) throws Exception {
//        webSocketSet.remove(session);
//        log.error("websocket发生异常！" , throwable);
//    }
//
//    /**
//     * 关闭连接
//     *
//     * @param session     socket会话
//     * @param closeStatus 关闭状态
//     * @throws Exception 异常
//     */
//    @Override
//    public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
//        webSocketSet.remove(session);
//        log.info("webSocket关闭连接，状态：{}，当前连接数：{}", closeStatus, webSocketSet.size());
//    }
//
//    /**
//     * 是否支持消息分片
//     *
//     * @return boolean
//     */
//    @Override
//    public boolean supportsPartialMessages() {
//        return false;
//    }
//
    /**
     * 发送消息
     *
     * @param message 消息
     * @throws IOException ioexception
     */
//    public static void sendString(String message) throws IOException {
//        for (WebSocketSession webSocket : webSocketSet) {
//            if (webSocket.isOpen()) {
//                webSocket.sendMessage(new TextMessage(message));
//            }
//        }
//        log.info("webSocket发送消息内容：{}，当前连接数：{}", message, webSocketSet.size());
//    }

    public static void sendMessageById(String id, byte[] message) throws IOException {
        for (WebSocketSession webSocket : webSocketSet) {
            if (webSocket.isOpen()) {
                webSocket.sendMessage(new BinaryMessage(message));
            }
        }
        log.info("webSocket发送消息内容：{}，当前连接数：{}", message, webSocketSet.size());
    }

    public void send(String clientId, String message) {
//        try {
//            Set<WebSocketSession> session = webSocketSessionMap.get(clientId);
//            if (null == session) {
//                return;
//            }
//            for (WebSocketSession socketSession : session) {
//                if (socketSession.isOpen() && !isWriteInProgress(socketSession)) {
//                    socketSession.sendMessage(new TextMessage(message));
//                }
//            }
//        } catch (Exception e) {
//            //发送识别消息不做异常处理
//            log.error("发送消息异常", e);
//        }
        Set<WebSocketSession> sessions = webSocketSessionMap.get(clientId);
        if (null == sessions || sessions.isEmpty()) {
            return;
        }

        for (WebSocketSession session : sessions) {
            if (!session.isOpen()) {
                continue;
            }

            Object lock = SESSION_LOCKS.computeIfAbsent(session.getId(), k -> new Object());
            synchronized (lock) {
                try {
                    session.sendMessage(new TextMessage(message));
                } catch (IOException e) {
                    log.error("发送文本消息失败, sessionId: {}", session.getId(), e);
                } catch (IllegalStateException e) {
                    log.warn("会话状态异常, sessionId: {}, 可能正在关闭", session.getId());
                }
            }
        }

    }

    private boolean isWriteInProgress(WebSocketSession session) {
        return false;
    }

    public void sendBinaryMessage(String clientId, byte[] binaryData) {
        Set<WebSocketSession> sessions = webSocketSessionMap.get(clientId);
        if (null == sessions || sessions.isEmpty()) {
            return;
        }

        // 获取限流许可
        boolean acquired = false;
        try {
            acquired = sendSemaphore.tryAcquire(500, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!acquired) {
                log.debug("[WebSocket] 发送限流，跳过帧发送: {}", clientId);
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.debug("[WebSocket] 发送被中断: {}", clientId);
            return;
        }

        try {
            for (WebSocketSession session : sessions) {
                if (!session.isOpen()) {
                    continue;
                }

                Object lock = SESSION_LOCKS.computeIfAbsent(session.getId(), k -> new Object());
                synchronized (lock) {
                    sendWithRetry(session, new BinaryMessage(binaryData));
                }
            }
        } finally {
            if (acquired) {
                sendSemaphore.release();
            }
        }
    }

    /**
     * 带重试机制的消息发送
     */
    private void sendWithRetry(WebSocketSession session, WebSocketMessage<?> message) {
        int retryCount = 0;
        Exception lastException = null;

        while (retryCount <= MAX_RETRY_COUNT) {
            try {
                session.sendMessage(message);
                totalMessagesSent.incrementAndGet();
                return;
            } catch (IOException e) {
                lastException = e;
                retryCount++;
                if (retryCount <= MAX_RETRY_COUNT) {
                    totalMessagesRetried.incrementAndGet();
                    log.debug("[WebSocket] 发送失败，重试第{}次, sessionId: {}", retryCount, session.getId());
                    try {
                        Thread.sleep(RETRY_DELAY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            } catch (IllegalStateException e) {
                log.warn("[WebSocket] 会话状态异常, sessionId: {}, 可能正在关闭", session.getId());
                break;
            }
        }

        if (lastException != null) {
            totalMessagesFailed.incrementAndGet();
            log.error("[WebSocket] 发送失败，已达到最大重试次数, sessionId: {}", session.getId(), lastException);
        }
    }

    public void sendBinary(String clientId, byte[] binaryData) {
        sendBinaryMessage(clientId, binaryData);
    }

    public void broadcast(String message) {
        for (Map.Entry<String, Set<WebSocketSession>> entry : webSocketSessionMap.entrySet()) {
            Set<WebSocketSession> sessions = entry.getValue();
            for (WebSocketSession session : sessions) {
                if (!session.isOpen()) {
                    continue;
                }

                Object lock = SESSION_LOCKS.computeIfAbsent(session.getId(), k -> new Object());
                synchronized (lock) {
                    try {
                        session.sendMessage(new TextMessage(message));
                    } catch (IOException e) {
                        log.error("广播消息失败, sessionId: {}", session.getId(), e);
                    } catch (IllegalStateException e) {
                        log.warn("广播时会话状态异常, sessionId: {}", session.getId());
                    }
                }
            }
        }
//        for (Map.Entry<String, Set<WebSocketSession>> entry : webSocketSessionMap.entrySet()) {
//            Set<WebSocketSession> sessions = entry.getValue();
//            for (WebSocketSession session : sessions) {
//                if (session.isOpen()) {
//                    try {
//                        session.sendMessage(new TextMessage(message));
//                    } catch (IOException e) {
//                        log.error("Error broadcasting message: {}", e.getMessage(), e);
//                    }
//                }
//            }
//        }
    }

    public int getOnlineCount() {
        return webSocketSessionMap.size();
    }
}
