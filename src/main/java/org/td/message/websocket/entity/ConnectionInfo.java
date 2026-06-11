package org.td.message.websocket.entity;

import lombok.Data;
import org.springframework.web.socket.WebSocketSession;
import org.td.message.common.enums.ConnectionStatus;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 连接初始类
 * @since : 2025-06-25
 */
@Data
public class ConnectionInfo {

    private String serverId;
    private String url;
    private Long cameraId;
    private String type;
    private String subtypes;
    private WebSocketSession session;
    // DISCONNECTED, CONNECTING, CONNECTED, ERROR
    private String status = ConnectionStatus.DISCONNECTED.getValue();
    private String error;
    private Date createdAt = new Date();
    private Date lastActivity;
    private List<MessageRecord> messages = new ArrayList<>();
    private List<BinaryMessageRecord> binaryMessages = new ArrayList<>();

    public ConnectionInfo(String serverId, String url) {
        this.serverId = serverId;
        this.url = url;
    }

    public boolean isConnected() {
        return "CONNECTED".equals(status) && session != null && session.isOpen();
    }

    public void addMessage(String direction, String content) {
        if (messages.size() > 100) {
            messages.remove(0); // 保留最近的100条消息
        }
        messages.add(new MessageRecord(direction, content, new Date()));
    }

    @Override
    public String toString() {
        return "ConnectionInfo{" +
            "serverId='" + serverId + '\'' +
            ", url='" + url + '\'' +
            ", status='" + status + '\'' +
            '}';
    }

    @Data
    public static class MessageRecord {
        private final String direction; // SENT or RECEIVED
        private final String content;
        private final Date timestamp;

        public MessageRecord(String direction, String content, Date timestamp) {
            this.direction = direction;
            this.content = content;
            this.timestamp = timestamp;
        }
    }

    public void addBinaryMessage(String direction, byte[] content) {
        if (binaryMessages.size() > 50) {
            binaryMessages.remove(0); // 保留最近的50条二进制消息
        }
        binaryMessages.add(new BinaryMessageRecord(direction, content, new Date()));
    }

    @Data
    public static class BinaryMessageRecord {
        private final String direction; // SENT or RECEIVED
        private final byte[] content;
        private final Date timestamp;
        private final String preview;
        private final int size;

        public BinaryMessageRecord(String direction, byte[] content, Date timestamp) {
            this.direction = direction;
            this.content = content;
            this.timestamp = timestamp;
            this.size = content.length;

            // 创建预览文本（如果是文本数据）
            String previewText = "[Binary Data]";
            if (isLikelyText(content)) {
                previewText = new String(content, 0, Math.min(content.length, 100), StandardCharsets.UTF_8);
                if (content.length > 100) {
                    previewText += "...";
                }
            }
            this.preview = previewText;
        }

        private boolean isLikelyText(byte[] data) {
            if (data.length == 0) return false;

            int textChars = 0;
            for (byte b : data) {
                // ASCII 可打印字符范围
                if ((b >= 0x20 && b <= 0x7E) || b == 0x09 || b == 0x0A || b == 0x0D) {
                    textChars++;
                }
            }

            // 如果超过90%的字节是可打印字符，则认为是文本
            return (textChars * 100.0 / data.length) > 90;
        }
    }
}
