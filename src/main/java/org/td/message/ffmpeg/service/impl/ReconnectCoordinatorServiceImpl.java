package org.td.message.ffmpeg.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RTopic;
import org.springframework.stereotype.Service;
import org.td.message.ffmpeg.service.ReconnectCoordinatorService;
import org.td.message.util.RedisUtils;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 重连协调服务实现
 * <p>基于 Redis 实现分布式重连协调，确保多实例部署时重连操作的原子性和一致性</p>
 */
@Slf4j
@Service
public class ReconnectCoordinatorServiceImpl implements ReconnectCoordinatorService {

    // Redis key 前缀
    private static final String LOCK_PREFIX = "ffmpeg:reconnect:lock:";
    private static final String STATUS_PREFIX = "ffmpeg:reconnect:status:";
    private static final String ATTEMPT_PREFIX = "ffmpeg:reconnect:attempt:";
    private static final String LAST_TIME_PREFIX = "ffmpeg:reconnect:last_time:";
    private static final String EVENT_TOPIC = "ffmpeg:reconnect:events";

    // 状态常量
    public static final String STATUS_RECONNECTING = "RECONNECTING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    // 事件类型常量
    public static final String EVENT_START = "START";
    public static final String EVENT_SUCCESS = "SUCCESS";
    public static final String EVENT_FAILED = "FAILED";

    // 本地缓存的事件处理器
    private final Map<String, ReconnectEventHandler> localHandlers = new ConcurrentHashMap<>();

    @Override
    public boolean tryAcquireReconnectLock(String sessionId, Duration leaseTime) {
        String lockKey = LOCK_PREFIX + sessionId;
        try {
            RLock lock = RedisUtils.getClient().getLock(lockKey);
            // 尝试获取锁，不等待，直接返回结果
            boolean acquired = lock.tryLock(0, leaseTime.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
            if (acquired) {
                log.info("[{}] 成功获取重连锁", sessionId);
            } else {
                log.debug("[{}] 重连锁已被其他实例持有", sessionId);
            }
            return acquired;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[{}] 获取重连锁被中断", sessionId);
            return false;
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 获取重连锁异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
            return false;
        }
    }

    @Override
    public void releaseReconnectLock(String sessionId) {
        String lockKey = LOCK_PREFIX + sessionId;
        try {
            RLock lock = RedisUtils.getClient().getLock(lockKey);
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
                log.info("[{}] 释放重连锁", sessionId);
            }
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 释放重连锁异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    @Override
    public void recordReconnectStatus(String sessionId, String status, int attempt) {
        String statusKey = STATUS_PREFIX + sessionId;
        try {
            // 存储状态信息
            String statusValue = status + ":" + attempt + ":" + System.currentTimeMillis();
            RedisUtils.setCacheObject(statusKey, statusValue, Duration.ofHours(1));
            log.debug("[{}] 记录重连状态: {}, 尝试次数: {}", sessionId, status, attempt);
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 记录重连状态异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    @Override
    public ReconnectStatus getReconnectStatus(String sessionId) {
        String statusKey = STATUS_PREFIX + sessionId;
        try {
            String statusValue = RedisUtils.getCacheObject(statusKey);
            if (statusValue == null) {
                return null;
            }
            String[] parts = statusValue.split(":");
            if (parts.length >= 3) {
                String status = parts[0];
                int attempt = Integer.parseInt(parts[1]);
                long lastTime = Long.parseLong(parts[2]);
                return new ReconnectStatus(status, attempt, lastTime, null);
            }
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 获取重连状态异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
        return null;
    }

    @Override
    public int incrementReconnectAttempt(String sessionId) {
        String attemptKey = ATTEMPT_PREFIX + sessionId;
        try {
            RAtomicLong atomic = RedisUtils.getClient().getAtomicLong(attemptKey);
            long attempt = atomic.incrementAndGet();
            // 设置过期时间为1小时
            atomic.expire(Duration.ofHours(1));
            log.debug("[{}] 重连尝试次数: {}", sessionId, attempt);
            return (int) attempt;
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 增加重连尝试次数异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
            return 1;
        }
    }

    @Override
    public void resetReconnectAttempt(String sessionId) {
        String attemptKey = ATTEMPT_PREFIX + sessionId;
        try {
            RedisUtils.deleteObject(attemptKey);
            log.debug("[{}] 重置重连尝试次数", sessionId);
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 重置重连尝试次数异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    @Override
    public boolean shouldDelayReconnect(String sessionId, int minDelaySecs) {
        String lastTimeKey = LAST_TIME_PREFIX + sessionId;
        try {
            Long lastTime = RedisUtils.getCacheObject(lastTimeKey);
            if (lastTime == null) {
                return false;
            }
            long elapsedSecs = (System.currentTimeMillis() - lastTime) / 1000;
            boolean shouldDelay = elapsedSecs < minDelaySecs;
            if (shouldDelay) {
                log.debug("[{}] 距离上次重连仅过去 {} 秒，需要延迟重连", sessionId, elapsedSecs);
            }
            return shouldDelay;
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 检查重连延迟异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
            return false;
        }
    }

    @Override
    public void recordLastReconnectTime(String sessionId) {
        String lastTimeKey = LAST_TIME_PREFIX + sessionId;
        try {
            RedisUtils.setCacheObject(lastTimeKey, System.currentTimeMillis(), Duration.ofHours(1));
            log.debug("[{}] 记录最后重连时间", sessionId);
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 记录最后重连时间异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    @Override
    public void publishReconnectEvent(String sessionId, String eventType) {
        try {
            String message = sessionId + ":" + eventType + ":" + System.currentTimeMillis();
            RedisUtils.publish(EVENT_TOPIC, message);
            log.info("[{}] 发布重连事件: {}", sessionId, eventType);
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 发布重连事件异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    @Override
    public void subscribeReconnectEvents(ReconnectEventHandler handler) {
        try {
            RedisUtils.subscribe(EVENT_TOPIC, String.class, message -> {
                try {
                    String[] parts = message.split(":");
                    if (parts.length >= 3) {
                        String sessionId = parts[0];
                        String eventType = parts[1];
                        long timestamp = Long.parseLong(parts[2]);
                        handler.handle(sessionId, eventType, timestamp);
                    }
                } catch (Exception e) {
                    log.debug("处理重连事件异常: {}", e.getMessage());
                }
            });
            log.info("已订阅重连事件主题");
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("订阅重连事件异常（可能是租户上下文问题）: {}", e.getMessage());
        }
    }

    @Override
    public void cleanupReconnectData(String sessionId) {
        try {
            RedisUtils.deleteObject(STATUS_PREFIX + sessionId);
            RedisUtils.deleteObject(ATTEMPT_PREFIX + sessionId);
            RedisUtils.deleteObject(LAST_TIME_PREFIX + sessionId);
            // 注意：不要删除锁，让锁自然过期
            log.info("[{}] 清理重连相关数据", sessionId);
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 清理重连数据异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 检查是否持有重连锁
     *
     * @param sessionId 会话ID
     * @return 是否持有锁
     */
    public boolean isLockHeldByCurrentThread(String sessionId) {
        String lockKey = LOCK_PREFIX + sessionId;
        try {
            RLock lock = RedisUtils.getClient().getLock(lockKey);
            return lock.isHeldByCurrentThread();
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 检查锁状态异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
            return false;
        }
    }

    /**
     * 强制释放重连锁（仅用于异常情况）
     *
     * @param sessionId 会话ID
     */
    public void forceReleaseReconnectLock(String sessionId) {
        String lockKey = LOCK_PREFIX + sessionId;
        try {
            RLock lock = RedisUtils.getClient().getLock(lockKey);
            lock.forceUnlock();
            log.warn("[{}] 强制释放重连锁", sessionId);
        } catch (Exception e) {
            // 捕获租户上下文问题等异常
            log.debug("[{}] 强制释放重连锁异常（可能是租户上下文问题）: {}", sessionId, e.getMessage());
        }
    }
}
