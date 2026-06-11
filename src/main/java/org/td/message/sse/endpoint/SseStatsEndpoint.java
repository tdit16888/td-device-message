package org.td.message.sse.endpoint;

import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;
import org.td.message.sse.manager.SseConnectionManager;

import java.util.HashMap;
import java.util.Map;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse监控类
 * @since : 2025-08-26
 */
@Component
@Endpoint(id = "sse-stats")
public class SseStatsEndpoint {

    private final SseConnectionManager connectionManager;

    public SseStatsEndpoint(SseConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @ReadOperation
    public Map<String, Object> sseStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("activeConnections", connectionManager.getActiveConnectionsCount());
        stats.put("timestamp", System.currentTimeMillis());
        return stats;
    }
}
