package org.td.message.websocket.handler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;
import org.td.message.websocket.manager.WebSocketClientManager;
import org.td.message.websocket.service.WebSocketService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 处理服务
 * @since : 2025-06-25
 */
@Slf4j
public class ClientWebSocketHandler extends BinaryWebSocketHandler {

    private final String serverId;
    private final WebSocketClientManager manager;

    // 用于分片消息的缓冲区
    private final Map<String, ByteArrayOutputStream> binaryBuffers = new HashMap<>();

    public ClientWebSocketHandler(String serverId,
                                  WebSocketClientManager manager) {
        this.serverId = serverId;
        this.manager = manager;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.info("Connection established with: {}", serverId);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            manager.handleMessage(serverId, message.getPayload());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

//    @Override
//    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
//        ByteBuffer payload = message.getPayload();
//        byte[] bytes = new byte[payload.remaining()];
//        payload.get(bytes);
//
//        // 处理二进制消息
//        //manager.handleBinaryMessage(serverId, bytes);
//    }

    @Override
    public void handleBinaryMessage(WebSocketSession session, BinaryMessage message) throws IOException {
        if (message.isLast()) {
            // 完整消息
            handleFullBinaryMessage(session, message);
        } else {
            // 分片消息
            handleFragmentedBinaryMessage(session, message);
        }
    }

    private void handleFullBinaryMessage(WebSocketSession session, BinaryMessage message) throws IOException {
        ByteBuffer payload = message.getPayload();
        byte[] bytes = new byte[payload.remaining()];
        payload.get(bytes);
        manager.handleBinaryMessage(serverId, bytes);
    }

    private void handleFragmentedBinaryMessage(WebSocketSession session, BinaryMessage message) {
        String bufferKey = session.getId() + "-" + serverId;

        ByteArrayOutputStream buffer = binaryBuffers.computeIfAbsent(
            bufferKey,
            k -> new ByteArrayOutputStream()
        );

        try {
            ByteBuffer payload = message.getPayload();
            byte[] bytes = new byte[payload.remaining()];
            payload.get(bytes);
            buffer.write(bytes);

            if (message.isLast()) {
                // 分片结束，处理完整消息
                byte[] fullMessage = buffer.toByteArray();
                manager.handleBinaryMessage(serverId, fullMessage);
                binaryBuffers.remove(bufferKey);
            }
        } catch (Exception e) {
            log.error("Error handling fragmented binary message: {}", e.getMessage());
            binaryBuffers.remove(bufferKey);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        log.info("Connection closed: {} - {}", serverId, status);
        manager.getConnectionInfo(serverId).setStatus("DISCONNECTED");

        // 清理分片缓冲区
        String bufferKey = session.getId() + "-" + serverId;
        binaryBuffers.remove(bufferKey);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("Transport error for {}: {}", serverId, exception.getMessage());
        manager.getConnectionInfo(serverId).setStatus("ERROR");
        manager.getConnectionInfo(serverId).setError(exception.getMessage());

        // 清理分片缓冲区
        String bufferKey = session.getId() + "-" + serverId;
        binaryBuffers.remove(bufferKey);
    }

//    private final String serverId;
//    private final WebSocketClientManager manager;
//    // 存储分片消息的缓冲区
//    private final Map<String, StringBuilder> messageFragments = new ConcurrentHashMap<>();
//
//    public ClientWebSocketHandler(String serverId, WebSocketClientManager manager) {
//        this.serverId = serverId;
//        this.manager = manager;
//    }
//
//    @Override
//    public void afterConnectionEstablished(WebSocketSession session) {
//        log.info("Connection established with: {}", serverId);
//    }
//
//    @Override
//    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
//        String payload = message.getPayload();
//        // 检查是否为消息片段
//        if (payload.startsWith("FRAGMENT_START:")) {
//            String messageId = payload.substring(14, 50); // 提取消息ID
//            messageFragments.computeIfAbsent(messageId, k -> new StringBuilder());
//        } else if (payload.startsWith("FRAGMENT:")) {
//            String[] parts = payload.split(":", 3);
//            if (parts.length == 3) {
//                String messageId = parts[1];
//                StringBuilder buffer = messageFragments.get(messageId);
//                if (buffer != null) {
//                    buffer.append(parts[2]);
//                }
//            }
//        } else if (payload.startsWith("FRAGMENT_END:")) {
//            String[] parts = payload.split(":", 2);
//            if (parts.length == 2) {
//                String messageId = parts[1];
//                StringBuilder buffer = messageFragments.remove(messageId);
//                if (buffer != null) {
//                    String fullMessage = buffer.toString();
//                    manager.handleMessage(serverId, fullMessage);
//                }
//            }
//        }
//        else {
//            // 处理普通消息
//            manager.handleMessage(serverId, payload);
//        }
////        manager.handleMessage(serverId, message.getPayload());
//    }
//
//    @Override
//    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
//        log.info("Connection closed: {} - {}", serverId, status);
//        manager.getConnectionInfo(serverId).setStatus("DISCONNECTED");
//    }
//
//    @Override
//    public void handleTransportError(WebSocketSession session, Throwable exception) {
//        log.error("Transport error for {}: {}", serverId, exception.getMessage());
//        manager.getConnectionInfo(serverId).setStatus("ERROR");
//        manager.getConnectionInfo(serverId).setError(exception.getMessage());
//    }
}
