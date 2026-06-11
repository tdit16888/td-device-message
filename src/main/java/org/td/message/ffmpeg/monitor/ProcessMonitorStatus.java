package org.td.message.ffmpeg.monitor;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 进程监控状态实体类
 * <p>存储在 Redis 中，用于实时监控所有 FFmpeg 进程的状态</p>
 *
 * @author claude
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProcessMonitorStatus implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 状态常量
     */
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_IDLE = "IDLE";
    public static final String STATUS_RECONNECTING = "RECONNECTING";
    public static final String STATUS_STOPPED = "STOPPED";
    public static final String STATUS_ERROR = "ERROR";

    /**
     * 会话ID
     */
    private String sessionId;

    /**
     * 流地址
     */
    private String streamUrl;

    /**
     * 任务类型
     */
    private Integer taskType;

    /**
     * 子类型
     */
    private String childrenType;

    /**
     * 流ID
     */
    private String streamId;

    /**
     * 进程状态: RUNNING, IDLE, RECONNECTING, STOPPED, ERROR
     */
    private String status;

    /**
     * 最后心跳时间（时间戳毫秒）
     */
    private Long lastHeartbeat;

    /**
     * 最后收到帧的时间（时间戳毫秒）
     */
    private Long lastFrameTime;

    /**
     * 进程是否存活
     */
    private Boolean processAlive;

    /**
     * 重连次数
     */
    private Integer reconnectCount;

    /**
     * 会话启动时间（时间戳毫秒）
     */
    private Long startTime;

    /**
     * 进程ID（如果可用）
     */
    private Long pid;

    /**
     * 错误信息
     */
    private String errorMessage;

    /**
     * 累计处理的帧数
     */
    private Long frameCount;

    /**
     * 空闲时长（秒）
     */
    private Long idleDurationSec;

    /**
     * 运行时长（秒）
     */
    private Long runningDurationSec;

    /**
     * 判断进程是否异常
     * <p>异常条件：进程已终止 或 心跳超时 或 无帧超时</p>
     *
     * @param heartbeatTimeoutSec 心跳超时秒数
     * @param noFrameTimeoutSec   无帧超时秒数
     * @return 是否异常
     */
    public boolean isAnomalous(long heartbeatTimeoutSec, long noFrameTimeoutSec) {
        long now = System.currentTimeMillis();

        // 进程已终止
        if (Boolean.FALSE.equals(processAlive)) {
            return true;
        }

        // 心跳超时
        if (lastHeartbeat != null && (now - lastHeartbeat) > heartbeatTimeoutSec * 1000) {
            return true;
        }

        // 无帧超时（仅在运行状态下检查）
        if (STATUS_RUNNING.equals(status) && lastFrameTime != null
            && (now - lastFrameTime) > noFrameTimeoutSec * 1000) {
            return true;
        }

        return false;
    }

    /**
     * 判断是否需要重连
     *
     * @return 是否需要重连
     */
    public boolean needsReconnect() {
        return !STATUS_RECONNECTING.equals(status) && !STATUS_STOPPED.equals(status);
    }

    /**
     * 获取运行时长（秒）
     */
    public long getRunningDurationSec() {
        if (startTime == null) {
            return 0;
        }
        return (System.currentTimeMillis() - startTime) / 1000;
    }

    /**
     * 获取空闲时长（秒）- 自最后一帧以来
     */
    public long getIdleDurationSec() {
        if (lastFrameTime == null) {
            return 0;
        }
        return (System.currentTimeMillis() - lastFrameTime) / 1000;
    }
}
