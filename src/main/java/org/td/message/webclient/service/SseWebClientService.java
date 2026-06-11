package org.td.message.webclient.service;

import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.domain.VideoFrame;

import java.util.Map;
import java.util.function.Consumer;

public interface SseWebClientService {

    String connect(SseConnection sseConnection,
                   Consumer<Map<String, Object>> messageHandler,
                   Consumer<Throwable> errorHandler);

    void sendMessage(String url, String clientId, String message);

    void disconnect(String clientId);

    Map<String, SseConnection> getActiveConnections();

    void sendVideoFrames(VideoFrame videoFrame);

    void cleanVideoSource(String sourceId);

    SseConnection getActiveConnectionByClientId(String sourceId);

    void sendDetectionVideoFrames(VideoFrame videoFrame);
}
