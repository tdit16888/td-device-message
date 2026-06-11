package org.td.message.ffmpeg.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.td.message.ffmpeg.config.FFmpegExecutor;
import org.td.message.ffmpeg.monitor.ProcessMonitorService;
import org.td.message.ffmpeg.monitor.ProcessMonitorStatus;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 进程监控控制器
 * <p>提供 FFmpeg 进程状态查询和手动重连接口</p>
 *
 * @author claude
 */
@Slf4j
@RestController
@RequestMapping("/api/ffmpeg/process")
@RequiredArgsConstructor
public class ProcessMonitorController {

    private final ProcessMonitorService processMonitorService;
    private final FFmpegExecutor ffmpegExecutor;

    /**
     * 获取所有进程状态
     *
     * @return 进程状态列表
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getAllProcessStatus() {
        try {
            List<ProcessMonitorStatus> statusList = processMonitorService.getAllProcessStatus();

            Map<String, Object> result = new HashMap<>();
            result.put("total", statusList.size());
            result.put("processes", statusList);

            // 统计各状态数量
            long runningCount = statusList.stream()
                .filter(s -> ProcessMonitorStatus.STATUS_RUNNING.equals(s.getStatus()))
                .count();
            long reconnectingCount = statusList.stream()
                .filter(s -> ProcessMonitorStatus.STATUS_RECONNECTING.equals(s.getStatus()))
                .count();
            long errorCount = statusList.stream()
                .filter(s -> ProcessMonitorStatus.STATUS_ERROR.equals(s.getStatus()))
                .count();
            long stoppedCount = statusList.stream()
                .filter(s -> ProcessMonitorStatus.STATUS_STOPPED.equals(s.getStatus()))
                .count();

            Map<String, Long> stats = new HashMap<>();
            stats.put("running", runningCount);
            stats.put("reconnecting", reconnectingCount);
            stats.put("error", errorCount);
            stats.put("stopped", stoppedCount);
            result.put("stats", stats);

            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("获取进程状态失败: {}", e.getMessage());
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    /**
     * 获取单个进程状态
     *
     * @param sessionId 会话ID
     * @return 进程状态
     */
    @GetMapping("/{sessionId}")
    public ResponseEntity<Map<String, Object>> getProcessStatus(@PathVariable String sessionId) {
        try {
            ProcessMonitorStatus status = processMonitorService.getProcessStatus(sessionId);
            if (status == null) {
                Map<String, Object> notFound = new HashMap<>();
                notFound.put("error", "会话不存在: " + sessionId);
                return ResponseEntity.notFound().build();
            }
            Map<String, Object> result = new HashMap<>();
            result.put("process", status);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("获取进程状态失败: {} - {}", sessionId, e.getMessage());
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    /**
     * 手动触发重连
     *
     * @param sessionId 会话ID
     * @return 操作结果
     */
    @PostMapping("/{sessionId}/reconnect")
    public ResponseEntity<Map<String, Object>> triggerReconnect(@PathVariable String sessionId) {
        try {
            // 检查会话是否存在
            if (ffmpegExecutor.getSession(sessionId) == null) {
                Map<String, Object> notFound = new HashMap<>();
                notFound.put("error", "会话不存在: " + sessionId);
                return ResponseEntity.notFound().build();
            }

            // 触发重连
            processMonitorService.triggerReconnect(sessionId);

            Map<String, Object> result = new HashMap<>();
            result.put("status", "reconnecting");
            result.put("sessionId", sessionId);
            result.put("message", "已触发重连");
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("触发重连失败: {} - {}", sessionId, e.getMessage());
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    /**
     * 获取活跃会话ID列表
     *
     * @return 会话ID列表
     */
    @GetMapping("/sessions")
    public ResponseEntity<Map<String, Object>> getActiveSessions() {
        try {
            var sessionIds = ffmpegExecutor.getActiveSessionIds();

            Map<String, Object> result = new HashMap<>();
            result.put("total", sessionIds.size());
            result.put("sessions", sessionIds);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("获取活跃会话失败: {}", e.getMessage());
            Map<String, Object> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    /**
     * 检查进程健康状态
     *
     * @return 健康检查结果
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> healthCheck() {
        try {
            List<ProcessMonitorStatus> statusList = processMonitorService.getAllProcessStatus();

            // 检查是否有异常进程
            long anomalyCount = statusList.stream()
                .filter(s -> s.isAnomalous(60, 90))
                .count();

            Map<String, Object> result = new HashMap<>();
            result.put("status", anomalyCount == 0 ? "healthy" : "unhealthy");
            result.put("totalProcesses", statusList.size());
            result.put("anomalyCount", anomalyCount);

            if (anomalyCount > 0) {
                // 列出异常进程
                List<Map<String, Object>> anomalies = statusList.stream()
                    .filter(s -> s.isAnomalous(60, 90))
                    .map(s -> {
                        Map<String, Object> m = new HashMap<>();
                        m.put("sessionId", s.getSessionId());
                        m.put("status", s.getStatus());
                        m.put("processAlive", s.getProcessAlive());
                        m.put("idleDurationSec", s.getIdleDurationSec());
                        return m;
                    })
                    .toList();
                result.put("anomalies", anomalies);
            }

            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("健康检查失败: {}", e.getMessage());
            Map<String, Object> error = new HashMap<>();
            error.put("status", "error");
            error.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }
}
