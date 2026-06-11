package org.td.message.ffmpeg.service;

import java.time.Duration;

/**
 * 重连协调服务接口
 * <p>使用 Redis 实现分布式重连协调</p>
 */
public interface ReconnectCoordinatorService {

    /**
     * 尝试获取重连锁
     * <p>使用 Redis 分布式锁确保同一时间只有一个重连操作</p>
     *
     * @param sessionId 会话ID
     * @param leaseTime 锁持有时间
     * @return 是否成功获取锁
     */
    boolean tryAcquireReconnectLock(String sessionId, Duration leaseTime);

    /**
     * 释放重连锁
     *
     * @param sessionId 会话ID
     */
    void releaseReconnectLock(String sessionId);

    /**
     * 记录重连状态
     *
     * @param sessionId 会话ID
     * @param status    状态 (RECONNECTING, SUCCESS, FAILED)
     * @param attempt   尝试次数
     */
    void recordReconnectStatus(String sessionId, String status, int attempt);

    /**
     * 获取重连状态
     *
     * @param sessionId 会话ID
     * @return 重连状态信息
     */
    ReconnectStatus getReconnectStatus(String sessionId);

    /**
     * 增加重连尝试次数
     *
     * @param sessionId 会话ID
     * @return 当前尝试次数
     */
    int incrementReconnectAttempt(String sessionId);

    /**
     * 重置重连尝试次数
     *
     * @param sessionId 会话ID
     */
    void resetReconnectAttempt(String sessionId);

    /**
     * 检查是否需要延迟重连
     * <p>基于 Redis 记录的最后重连时间，避免频繁重连</p>
     *
     * @param sessionId    会话ID
     * @param minDelaySecs 最小延迟秒数
     * @return 是否需要延迟
     */
    boolean shouldDelayReconnect(String sessionId, int minDelaySecs);

    /**
     * 记录最后重连时间
     *
     * @param sessionId 会话ID
     */
    void recordLastReconnectTime(String sessionId);

    /**
     * 发布重连事件
     *
     * @param sessionId 会话ID
     * @param eventType 事件类型 (START, SUCCESS, FAILED)
     */
    void publishReconnectEvent(String sessionId, String eventType);

    /**
     * 订阅重连事件
     *
     * @param handler 事件处理器
     */
    void subscribeReconnectEvents(ReconnectEventHandler handler);

    /**
     * 清理会话的重连相关数据
     *
     * @param sessionId 会话ID
     */
    void cleanupReconnectData(String sessionId);

    /**
     * 重连状态信息
     */
    class ReconnectStatus {
        private final String status;
        private final int attempt;
        private final long lastReconnectTime;
        private final String lastError;

        public ReconnectStatus(String status, int attempt, long lastReconnectTime, String lastError) {
            this.status = status;
            this.attempt = attempt;
            this.lastReconnectTime = lastReconnectTime;
            this.lastError = lastError;
        }

        public String getStatus() {
            return status;
        }

        public int getAttempt() {
            return attempt;
        }

        public long getLastReconnectTime() {
            return lastReconnectTime;
        }

        public String getLastError() {
            return lastError;
        }

        public boolean isReconnecting() {
            return "RECONNECTING".equals(status);
        }

        public boolean isSuccess() {
            return "SUCCESS".equals(status);
        }

        public boolean isFailed() {
            return "FAILED".equals(status);
        }
    }

    /**
     * 重连事件处理器
     */
    @FunctionalInterface
    interface ReconnectEventHandler {
        void handle(String sessionId, String eventType, long timestamp);
    }
}
