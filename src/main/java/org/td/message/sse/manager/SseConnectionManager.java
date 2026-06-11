package org.td.message.sse.manager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.td.message.sse.domain.ClientInfo;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse消息管理类
 * @since : 2025-08-26
 */
@Component
public class SseConnectionManager {

    private static final Logger logger = LoggerFactory.getLogger(SseConnectionManager.class);

    // 使用ConcurrentHashMap存储连接，支持高并发
    private final ConcurrentMap<String, SseEmitter> connections = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, ClientInfo> clientInfoMap = new ConcurrentHashMap<>();

    public SseEmitter createEmitter(String clientId, long timeout) {
        // 移除旧连接（如果存在）
        removeConnection(clientId);

        SseEmitter emitter = new SseEmitter(timeout);
        connections.put(clientId, emitter);

        // 设置超时和完成回调
        emitter.onTimeout(() -> {
            logger.info("Emitter timeout for client: {}", clientId);
            removeConnection(clientId);
        });

        emitter.onCompletion(() -> {
            logger.info("Emitter completed for client: {}", clientId);
            removeConnection(clientId);
        });

        emitter.onError((ex) -> {
            logger.error("Emitter error for client: " + clientId, ex);
            removeConnection(clientId);
        });

        return emitter;
    }

    public void sendMessage(String clientId, Object data) throws IOException {
        SseEmitter emitter = connections.get(clientId);
        if (emitter != null) {
            try {
                emitter.send(SseEmitter.event()
                    .data(data)
                    .id(UUID.randomUUID().toString())
                    .name("message")
                    .reconnectTime(5000L));
            } catch (IllegalStateException e) {
                logger.warn("Client {} connection is closed, removing from connections", clientId);
                removeConnection(clientId);
                throw e;
            }
        } else {
            throw new IOException("No active connection for client: " + clientId);
        }
    }

    public void broadcast(Object data) {
        List<String> disconnectedClients = new ArrayList<>();

        connections.forEach((clientId, emitter) -> {
            try {
                emitter.send(SseEmitter.event()
                    .data(data)
                    .id(UUID.randomUUID().toString())
                    .name("broadcast")
                    .reconnectTime(5000L));
            } catch (Exception e) {
                logger.warn("Failed to send broadcast to client: {}", clientId, e);
                disconnectedClients.add(clientId);
            }
        });

        // 清理断开连接的客户端
        disconnectedClients.forEach(this::removeConnection);
    }

    public void removeConnection(String clientId) {
        SseEmitter emitter = connections.remove(clientId);
        if (emitter != null) {
            emitter.complete();
        }
        clientInfoMap.remove(clientId);
    }

    public boolean hasConnection(String clientId) {
        return connections.containsKey(clientId);
    }

    public int getActiveConnectionsCount() {
        return connections.size();
    }

    public Set<String> getActiveClientIds() {
        return Collections.unmodifiableSet(connections.keySet());
    }

    // 客户端信息管理方法
    public void registerClientInfo(String clientId, ClientInfo info) {
        clientInfoMap.put(clientId, info);
    }

    public ClientInfo getClientInfo(String clientId) {
        return clientInfoMap.get(clientId);
    }
}
