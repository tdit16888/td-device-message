package org.td.message.webclient.sse.service;

import org.td.message.webclient.domain.SseConnection;

import java.util.Map;

/**
 * SSE 流监控服务
 * <p>兜底策略：定时检查帧数据流转，无帧则触发完全重连</p>
 *
 * @author : Zhang Hong Yang
 * @since : 2025-05-09
 */
public interface SseStreamWatchdogService {

    /**
     * 启动监控
     */
    void start();

    /**
     * 停止监控
     */
    void stop();

    /**
     * 注册需要监控的连接
     * @param clientId 客户端ID
     */
    void register(String clientId);

    /**
     * 取消监控
     * @param clientId 客户端ID
     */
    void unregister(String clientId);

    /**
     * 手动触发完全重启（用于测试或外部调用）
     * @param clientId 客户端ID
     * @return 是否成功触发
     */
    boolean forceFullRestart(String clientId);

    /**
     * 获取所有活跃连接的状态
     * @return 连接状态Map
     */
    Map<String, SseConnection> getActiveConnectionsStatus();
}
