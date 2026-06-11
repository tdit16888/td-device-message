package org.td.message.websocket.service;


import org.td.message.websocket.entity.ConnectionInfo;

import java.io.IOException;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : websocket服务
 * @since : 2025-07-05
 */
public interface WebSocketService {


    /**
     * 处理统一消息
     * @param connectionInfo 连接信息
     * @param message 消息
     * @param binaryData 二进制数据
     */
    void handleUnifiedMessage(ConnectionInfo connectionInfo, String message, byte[] binaryData) throws IOException;

    String getServerId();

    /**
     * 发送视频帧给客户端
     * @param clientId 客户端ID
     * @param frameData 帧数据
     */
    void sendFrame(String clientId, byte[] frameData);

    /**
     * 发送消息给客户端
     * @param clientId 客户端ID
     * @param message 消息
     */
    void sendMessage(String clientId, String message);

    /**
     * 广播消息给所有客户端
     * @param message 消息
     */
    void broadcastMessage(String message);

    /**
     * 获取在线客户端数量
     * @return 在线客户端数量
     */
    int getOnlineClientCount();
}
