package org.td.message.webclient.domain;

import lombok.Getter;
import lombok.Setter;
import org.td.message.task.domain.TaskRules;
import reactor.core.Disposable;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * SSE连接信息类
 */
@Setter
@Getter
public class SseConnection {
    // 客户户端ID
    private String clientId;
    // 任务ID
    private Integer taskId;
    // SSE连接地址
    private String url;
    // SSE订阅
    private Disposable subscription;
    // 摄像头地址
    private String cameraUrl;
    // 任务类型
    private Integer taskType;
    // 子任务类型
    private String taskChildrenType;
    //规则ID
    private String ruleIds;
    //规则列表
    private List<TaskRules> taskRules;
    //流ID
    private String streamId;

    // ==================== 兜底监控相关 ====================
    /**
     * 最后一次收到SSE消息的时间戳（毫秒）
     */
    private final AtomicLong lastMessageTime = new AtomicLong(System.currentTimeMillis());

    /**
     * 更新最后消息时间
     */
    public void updateLastMessageTime() {
        this.lastMessageTime.set(System.currentTimeMillis());
    }

    /**
     * 获取距离上次消息的空闲时间（毫秒）
     */
    public long getIdleTimeMillis() {
        return System.currentTimeMillis() - lastMessageTime.get();
    }

}
