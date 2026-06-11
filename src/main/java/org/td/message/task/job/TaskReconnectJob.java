package org.td.message.task.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.td.common.core.domain.Result;
import org.td.message.ffmpeg.monitor.ProcessMonitorStatus;
import org.td.message.ffmpeg.service.FrameConsumerService;
import org.td.message.task.domain.TdCameraTask;
import org.td.message.task.domain.bo.TdCameraTaskBo;
import org.td.message.task.service.TdCameraTaskService;
import org.td.message.webclient.domain.SseConnection;
import org.td.message.webclient.service.SseWebClientService;

import java.util.List;
import java.util.Map;

import static org.td.common.core.constant.DataTypeConstants.OK;

/**
 * 任务重连定时任务
 * <p>
 * 职责：定期检查所有开启状态的任务，查询任务对应的会话是否有帧输出，
 * 如果任务开启但没有帧输出或帧长时间无增长，触发重连。
 * </p>
 *
 * <p>
 * 异常判定条件：
 * 1. 进程已终止 - 触发重连
 * 2. 会话状态为 STOPPED - 触发重连
 * 3. 帧计数异常（低于最小阈值）- 触发重连
 * 4. 长时间无帧输出（超过超时时间）- 触发重连
 * 5. 会话不存在但任务开启 - 重新启动任务
 * </p>
 *
 * @author zhanghongyang
 * @since 2025-08-28
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TaskReconnectJob {

    /**
     * 无帧输出超时时间（秒）
     * 超过此时间没有帧输出则判定为异常
     */
    private static final long NO_FRAME_TIMEOUT_SEC = 60;

    /**
     * 最小帧计数阈值
     * 帧计数低于此值认为没有正常输出帧
     */
    private static final long MIN_FRAME_COUNT = 10;

    /**
     * 重连冷却时间（秒）
     * 防止频繁重连
     */
    private static final long RECONNECT_COOLDOWN_SEC = 30;

    private final TdCameraTaskService tdCameraTaskService;

    @Lazy
    @Autowired
    private SseWebClientService sseWebClientService;


//    @Lazy
//    @Autowired
//    private SseStreamWatchdogService sseStreamWatchdogService;

    private final FrameConsumerService frameConsumerService;

    /**
     * 上次重连时间记录（用于冷却控制）
     */
    private final Map<String, Long> lastReconnectTimeMap = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 定时检查任务状态
     * 每 60 秒执行一次
     */
    @Scheduled(fixedRate = 30000, initialDelay = 10000)
    public void checkRunningTasks() {
        log.info("[TaskReconnectJob] ========== 开始检查开启状态的任务 ==========");
        try {
            // 1. 查询所有开启状态的任务
            List<TdCameraTask> runningTasks = getRunningTasks();
            if (runningTasks.isEmpty()) {
                log.info("[TaskReconnectJob] 当前无开启状态的任务");
                return;
            }
            log.info("[TaskReconnectJob] 共有 {} 个开启状态的任务", runningTasks.size());

            int reconnectCount = 0;

            // 2. 遍历每个任务检查帧状态
            for (TdCameraTask task : runningTasks) {
                try {
                    boolean needsAction = checkTaskFrameStatus(task);
                    if (needsAction) {
                        reconnectCount++;
                    }
                } catch (Exception e) {
                    log.error("[TaskReconnectJob] 检查任务 {} 异常: {}", task.getCameraTaskId(), e.getMessage());
                }
            }

            log.info("[TaskReconnectJob] ========== 检查完成，需重连: {} 个 ==========", reconnectCount);

        } catch (Exception e) {
            log.error("[TaskReconnectJob] 执行异常: {}", e.getMessage(), e);
        }
    }

    /**
     * 查询所有开启状态的任务
     *
     * @return 开启状态的任务列表
     */
    private List<TdCameraTask> getRunningTasks() {
        QueryWrapper<TdCameraTask> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("task_status", OK);  // 1=开启
        return tdCameraTaskService.list(queryWrapper);
    }

    /**
     * 检查单个任务的帧状态
     *
     * @param task 任务对象
     * @return 是否触发了重连或重启操作
     */
    private boolean checkTaskFrameStatus(TdCameraTask task) {
        Long cameraId = task.getCameraId();
        Integer taskType = task.getTaskType();
        String sessionId = buildSessionId(cameraId, taskType);

        log.debug("[TaskReconnectJob] 检查任务: cameraId={}, taskType={}, sessionId={}",
            cameraId, taskType, sessionId);

        // 1. 获取会话状态
        SseConnection connection = sseWebClientService.getActiveConnectionByClientId(sessionId);

        //获取发送帧时间
        Long sendFrameTime = frameConsumerService.getFrameSendInterval(sessionId);

        if (sendFrameTime == null) {
            log.warn("[TaskReconnectJob] 帧发送时间间隔为 null: {}, 触发重新启动任务", sessionId);
            triggerTaskRestart(task);
            return true;
        }
        if (sendFrameTime >= 120) {
            log.warn("[TaskReconnectJob] 帧发送时间间隔过长: {}, 触发重新启动任务", sessionId);
            triggerTaskRestart(task);
            return true;
        }

        // 2. 会话不存在，需要重新启动任务
        if (connection == null) {
            log.warn("[TaskReconnectJob] 会话不存在: {}, 触发重新启动任务", sessionId);
            triggerTaskRestart(task);
            return true;
        }

        // 3. 获取帧状态信息（从 Redis 获取）
//        ProcessMonitorStatus status =
//            sseStreamWatchdogService.getActiveConnectionsStatus()
//                .isEmpty() ? null : getProcessStatusFromRedis(sessionId);
//
//        if (status == null) {
//            // 无法获取状态，默认需要检查
//            log.warn("[TaskReconnectJob] 无法获取会话 {} 的状态信息", sessionId);
//            return false;
//        }
//
//        // 4. 检查进程是否存活
//        if (Boolean.FALSE.equals(status.getProcessAlive())) {
//            log.warn("[TaskReconnectJob] 进程已终止: {}, 触发重连", sessionId);
//            forceReconnect(sessionId);
//            return true;
//        }
//
//        // 5. 检查会话状态
//        if (org.td.message.ffmpeg.monitor.ProcessMonitorStatus.STATUS_STOPPED.equals(status.getStatus())) {
//            log.warn("[TaskReconnectJob] 会话状态为 STOPPED: {}, 触发重连", sessionId);
//            forceReconnect(sessionId);
//            return true;
//        }
//
//        // 6. 检查帧计数
//        Long frameCount = status.getFrameCount();
//        if (frameCount != null && frameCount < MIN_FRAME_COUNT) {
//            log.warn("[TaskReconnectJob] 帧计数异常: sessionId={}, frameCount={}, 触发重连", sessionId, frameCount);
//            forceReconnect(sessionId);
//            return true;
//        }
//
//        // 7. 检查空闲时间
//        Long idleSec = status.getIdleDurationSec();
//        if (idleSec != null && idleSec > NO_FRAME_TIMEOUT_SEC) {
//            log.warn("[TaskReconnectJob] 长时间无帧输出: sessionId={}, idleSec={}, 触发重连", sessionId, idleSec);
//            forceReconnect(sessionId);
//            return true;
//        }
        log.info("[TaskReconnectJob] 任务正常: sessionId={}, sendTime={}",
            sessionId, sendFrameTime);
        return false;
    }

    /**
     * 从 Redis 获取进程状态
     *
     * @param sessionId 会话ID
     * @return 进程状态
     */
//    private ProcessMonitorStatus getProcessStatusFromRedis(String sessionId) {
//        try {
//            // 通过 SseStreamWatchdogService 获取活跃连接状态
//            Map<String, SseConnection> connections = sseStreamWatchdogService.getActiveConnectionsStatus();
//            SseConnection conn = connections.get(sessionId);
//            if (conn == null) {
//                return null;
//            }
//
//            // 构建基本状态
//            return org.td.message.ffmpeg.monitor.ProcessMonitorStatus.builder()
//                .sessionId(sessionId)
//                .processAlive(true)
//                .frameCount(0L)
//                .idleDurationSec(conn.getIdleTimeMillis() / 1000)
//                .lastFrameTime(conn.getLastMessageTime().get())
//                .status(org.td.message.ffmpeg.monitor.ProcessMonitorStatus.STATUS_RUNNING)
//                .build();
//        } catch (Exception e) {
//            log.warn("[TaskReconnectJob] 获取 Redis 状态失败: sessionId={}, error={}", sessionId, e.getMessage());
//            return null;
//        }
//    }

    /**
     * 构建会话ID
     * <p>格式: cameraId_taskType</p>
     *
     * @param cameraId 摄像头ID
     * @param taskType 任务类型
     * @return 会话ID
     */
    private String buildSessionId(Long cameraId, Integer taskType) {
        return cameraId + "_" + taskType;
    }

    /**
     * 触发任务重新启动
     * <p>当会话不存在时调用此方法</p>
     *
     * @param task 任务对象
     */
    private void triggerTaskRestart(TdCameraTask task) {
        String sessionId = buildSessionId(task.getCameraId(), task.getTaskType());

        // 检查冷却时间
        if (isInCooldown(sessionId)) {
            log.debug("[TaskReconnectJob] 任务 {} 在冷却期内，跳过重启", task.getCameraTaskId());
            return;
        }

        try {
            log.info("[TaskReconnectJob] 重新启动任务: cameraTaskId={}, sessionId={}",
                task.getCameraTaskId(), sessionId);

            //先结束掉旧会话
            tdCameraTaskService.disTask(sessionId);

            // 构建请求参数，用于重连
            TdCameraTaskBo cameraTaskBo = new TdCameraTaskBo();
            cameraTaskBo.setCameraTaskId(task.getCameraTaskId());
            cameraTaskBo.setCameraId(task.getCameraId());
            cameraTaskBo.setCameraUrl(task.getCameraUrl());
            cameraTaskBo.setTaskType(task.getTaskType());
            cameraTaskBo.setTaskChildrenType(task.getTaskChildrenType());
            cameraTaskBo.setTaskStatus(OK);  // 开启任务

            // 获取规则信息
            if (task.getRuleIds() != null) {
                cameraTaskBo.setRuleIds(task.getRuleIds());
            }
            if (task.getTaskRules() != null) {
//                cameraTaskBo.setTaskRules(
//                    com.alibaba.fastjson2.JSONObject.parseArray(
//                        task.getTaskRules(),
//                        org.td.message.task.domain.TaskRules.class
//                    )
//                );
            }

            // 调用服务重启任务
            Result result = tdCameraTaskService.startOrEndTask(cameraTaskBo);

            if (result != null && result.getCode() == 200) {
                log.info("[TaskReconnectJob] 任务重启成功: cameraTaskId={}", task.getCameraTaskId());
                recordReconnectTime(sessionId);
            } else {
                log.error("[TaskReconnectJob] 任务重启失败: cameraTaskId={}, result={}",
                    task.getCameraTaskId(), result);
            }
        } catch (Exception e) {
            log.error("[TaskReconnectJob] 任务重启异常: cameraTaskId={}, error={}",
                task.getCameraTaskId(), e.getMessage(), e);
        }
    }

//    /**
//     * 强制重连会话
//     * <p>调用 SseStreamWatchdogService 的强制重启方法</p>
//     *
//     * @param sessionId 会话ID
//     */
//    private void forceReconnect(String sessionId) {
//        // 检查冷却时间
//        if (isInCooldown(sessionId)) {
//            log.debug("[TaskReconnectJob] 会话 {} 在冷却期内，跳过重连", sessionId);
//            return;
//        }
//
//        try {
//            log.info("[TaskReconnectJob] 触发强制重连: sessionId={}", sessionId);
//
//            boolean success = sseStreamWatchdogService.forceFullRestart(sessionId);
//
//            if (success) {
//                log.info("[TaskReconnectJob] 强制重连成功: sessionId={}", sessionId);
//                recordReconnectTime(sessionId);
//            } else {
//                log.warn("[TaskReconnectJob] 强制重连失败: sessionId={}", sessionId);
//            }
//        } catch (Exception e) {
//            log.error("[TaskReconnectJob] 强制重连异常: sessionId={}, error={}", sessionId, e.getMessage(), e);
//        }
//    }

    /**
     * 检查是否在冷却期内
     *
     * @param sessionId 会话ID
     * @return 是否在冷却期内
     */
    private boolean isInCooldown(String sessionId) {
        Long lastReconnectTime = lastReconnectTimeMap.get(sessionId);
        if (lastReconnectTime == null) {
            return false;
        }
        long elapsed = System.currentTimeMillis() - lastReconnectTime;
        return elapsed < RECONNECT_COOLDOWN_SEC * 1000;
    }

    /**
     * 记录重连时间
     *
     * @param sessionId 会话ID
     */
    private void recordReconnectTime(String sessionId) {
        lastReconnectTimeMap.put(sessionId, System.currentTimeMillis());
    }
}
