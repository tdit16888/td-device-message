package org.td.message.webclient.sse.service;

import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.domain.VideoFrame;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : sse客户端服务层
 * @since : 2025-08-28
 */
public interface SseClientService {


    void disconnectAll();

    void sendMessageToService(String url, String clientId, String message);

    boolean connectToService(SseConnection sseConnection);

    /**
     * 专用于重连的 SSE 连接方法
     * <p>不启动新的 ffmpeg 进程，仅重新建立 SSE 连接</p>
     * @param sseConnection SSE连接信息
     * @param existingSessionId 已存在的会话ID
     * @return 连接是否成功
     */
    boolean connectToServiceForReconnect(SseConnection sseConnection, String existingSessionId);

    void sendVideoFrames(VideoFrame videoFrame);

    void disconnectByClientId(String clientId);

    void cleanVideoSource(String sourceId);

    SseConnection getActiveConnectionByClientId(String sessionId);

    void sendDetectionVideoFrames(VideoFrame videoFrame);

    void disconnectSse(String sessionId);

    /**
     * 取消 SSE 流监控（断开连接时调用）
     * @param clientId 客户端ID
     */
    void unregisterWatchdog(String clientId);
}
